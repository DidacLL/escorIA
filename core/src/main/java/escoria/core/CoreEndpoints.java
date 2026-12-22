package escoria.core;

import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import escoria.protocol.FamilyDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.NotificationResponse;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunRequest;
import escoria.protocol.RunSummary;
import escoria.protocol.TypeDTO;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Process-boundary request dispatcher for {@link CoreServer}.
 *
 * <p>Adapts incoming JSON {@link Request}s to {@link Core}, {@link RunExecutor}, {@link Database}
 * and {@link RoutineCompiler}, keeping transport and JSON concerns out of {@code Core}. All JSON
 * conversion here runs on socket worker threads, never on Operation execution threads.
 */
public class CoreEndpoints {

    private final Core core;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    public CoreEndpoints(Core core) {
        this.core = core;
    }

    /** Dispatches one protocol request by method name and wraps either the result or error string. */
    public Response handle(Request request) {
        try {
            Object result = switch (request.method()) {
                case "run" -> run(
                    mapper.treeToValue(
                        request.arguments(),
                        RunRequest.class
                    )
                );

                case "getRun" -> getRun(
                    mapper.treeToValue(request.arguments(), UUID.class)
                );

                case "getSessionRunSummaries" -> getSessionRunSummaries();

                case "getRunSummaries" -> getRunSummaries();

                case "getOperations" -> getOperations();

                case "getFamilies" -> getFamilies();

                case "getSystemResources" -> core.getSystemResources();

                case "getRoutines" -> core.getDatabase().getRoutines();

                case "saveRoutine" -> {
                    var source = mapper.treeToValue(
                        request.arguments(), RoutineSource.class
                    );
                    synchronized (core.getRoutineCompiler()) {
                        // Wait for the async writer so subsequent reads see the saved source.
                        core.getDatabase().saveRoutine(source).join();
                    }
                    yield null;
                }

                case "compileRoutine" -> {
                    var source = mapper.treeToValue(
                        request.arguments(), RoutineSource.class
                    );
                    var compiler = core.getRoutineCompiler();
                    synchronized (compiler) {
                        // Always save before compiling so failed edits stay preserved in SQLite.
                        core.getDatabase().saveRoutine(source).join();
                        yield compiler.compile(source);
                    }
                }

                case "deleteRoutine" -> {
                    deleteRoutine(mapper.treeToValue(request.arguments(), String.class));
                    yield null;
                }

                case "getNotifications" -> core.getNotifications();

                case "respondNotification" -> {
                    var reply = mapper.treeToValue(
                        request.arguments(), NotificationResponse.class
                    );
                    core.respondNotification(reply.id(), reply.answer());
                    yield null;
                }

                case "stop" -> {
                    // CoreServer initiates shutdown after writing this process identity.
                    yield ProcessHandle.current().pid();
                }

                default -> throw new IllegalArgumentException(
                    "Unknown method: " + request.method()
                );
            };

            return new Response(
                mapper.valueToTree(result),
                null
            );

        } catch (Exception exception) {
            return new Response(null, exception.toString());
        }
    }

    private void deleteRoutine(String className) throws IOException {
        if (className == null || className.isBlank()) {
            throw new IllegalArgumentException("A Routine class name is required.");
        }

        var compiler = core.getRoutineCompiler();
        var database = core.getDatabase();
        synchronized (compiler) {
            if (database.getRoutine(className) == null) {
                return;
            }
            // Keep the editable source if file removal fails so deletion can be retried.
            compiler.deleteCompiledRoutine(className);
            database.deleteRoutine(className).join();
        }
    }

    private List<OperationDTO> getOperations() {
        var families = core.getFamilies().values();

        return core.getOperations().values().stream()
            .map(info -> new OperationDTO(
                info.type().getName(),
                Operation.titleOf(info.type()),
                Operation.descriptionOf(info.type()),
                describeType(info.inputType(), new HashSet<>()),
                describeType(info.outputType(), new HashSet<>()),
                families.stream()
                    .map(Core.FamilyInfo::type)
                    .filter(family -> family.isAssignableFrom(info.type()))
                    .map(Class::getName)
                    .sorted()
                    .toList()
            ))
            .sorted(Comparator.comparing(OperationDTO::className))
            .toList();
    }

    /**
     * Builds a recursive {@link TypeDTO} using ordinary Java reflection so frontends can render
     * controls for records, arrays, {@code Collection} fields and enums without loading Operation
     * classes. {@code seen} guards the active recursion path against cyclic records.
     */
    private static TypeDTO describeType(Type type, Set<Class<?>> seen) {
        if (type instanceof Class<?> clazz) {
            String desc = Operation.descriptionOf(clazz);
            if (clazz.isArray()) {
                return new TypeDTO(
                    clazz.getCanonicalName(),
                    desc,
                    describeType(clazz.getComponentType(), seen),
                    null,
                    null
                );
            }
            if (clazz.isEnum()) {
                var values = Arrays.stream(clazz.getEnumConstants())
                    .map(constant -> ((Enum<?>) constant).name())
                    .toList();
                return new TypeDTO(clazz.getCanonicalName(), desc, null, null, values);
            }
            if (clazz.isRecord() && seen.add(clazz)) {
                try {
                    var fields = Arrays.stream(clazz.getRecordComponents())
                        .map(component -> new FieldDTO(
                            component.getName(),
                            Operation.descriptionOf(component),
                            describeType(component.getGenericType(), seen)
                        ))
                        .toList();
                    return new TypeDTO(clazz.getCanonicalName(), desc, null, fields, null);
                } finally {
                    seen.remove(clazz);
                }
            }
            return new TypeDTO(clazz.getCanonicalName(), desc, null, null, null);
        }

        if (type instanceof ParameterizedType pt
            && pt.getRawType() instanceof Class<?> raw
            && Collection.class.isAssignableFrom(raw)
            && pt.getActualTypeArguments().length == 1) {
            return new TypeDTO(
                type.getTypeName(),
                "",
                describeType(pt.getActualTypeArguments()[0], seen),
                null,
                null
            );
        }

        return new TypeDTO(type.getTypeName(), "", null, null, null);
    }

    private List<FamilyDTO> getFamilies() {
        return core.getFamilies().values().stream()
            .map(info -> new FamilyDTO(
                info.type().getName(),
                info.inputType().getCanonicalName(),
                info.outputType().getCanonicalName()
            ))
            .sorted(Comparator.comparing(FamilyDTO::className))
            .toList();
    }

    /** Returns the session Run from memory when present, falling back to SQLite for earlier sessions. */
    private RunDTO getRun(UUID id) {
        var run = core.getRunExecutor().getRun(id);
        return run != null
            ? toDTO(run)
            : core.getDatabase().getRun(id);
    }

    /** Returns lightweight summaries for all Runs retained in memory for the current session, newest first. */
    private List<RunSummary> getSessionRunSummaries() {
        return core.getRunExecutor().getRuns().stream()
            .map(this::toSummary)
            .sorted(Comparator.comparing(
                RunSummary::startedAt,
                Comparator.nullsFirst(Comparator.reverseOrder())
            ))
            .toList();
    }

    /** Merges historical SQLite Run summaries with fresher in-memory session Runs, newest first. */
    private List<RunSummary> getRunSummaries() {
        var byId = new LinkedHashMap<UUID, RunSummary>();

        for (var recorded : core.getDatabase().getRunSummaries()) {
            byId.put(recorded.id(), recorded);
        }
        for (var sessionRun : core.getRunExecutor().getRuns()) {
            byId.put(sessionRun.getId(), toSummary(sessionRun));
        }

        return byId.values().stream()
            .sorted(Comparator.comparing(
                RunSummary::startedAt,
                Comparator.nullsFirst(Comparator.reverseOrder())
            ))
            .toList();
    }

    private RunSummary toSummary(Run run) {
        var finishedAt = run.getFinishedAt();
        return new RunSummary(
            run.getId(),
            run.getCallerId(),
            run.getOperation().getClass().getName(),
            run.getStartedAt(),
            finishedAt,
            finishedAt != null && run.getException() != null
        );
    }

    /** Converts an in-memory Run to its wire DTO on the socket thread (never on the Run thread). */
    private RunDTO toDTO(Run run) {
        // Read finishedAt first (volatile) so happens-before guarantees output, exception and startedAt are visible.
        // Suppress output/failure while finishedAt is still null so snapshots are never torn.
        var finishedAt = run.getFinishedAt();
        var startedAt = run.getStartedAt();
        var input = run.getInput();
        var output = finishedAt == null ? null : run.getOutput();
        var failure = finishedAt == null ? null : run.getException();
        var checkpoint = run.getCheckpoint();

        return new RunDTO(
            run.getId(),
            run.getCallerId(),
            run.getOperation().getClass().getName(),
            input == null ? null : mapper.valueToTree(input),
            run.getIntermediateOutputs().stream()
                .map(value -> mapper.<JsonNode>valueToTree(value))
                .toList(),
            failure == null && output != null ? mapper.valueToTree(output) : null,
            startedAt,
            finishedAt,
            failure == null ? null : failure.toString(),
            checkpoint == null ? null : mapper.valueToTree(checkpoint)
        );
    }

    /** Decodes JSON input into the discovered concrete {@code inputType} and starts the Operation. */
    private UUID run(RunRequest request) {
        var info = core.getOperations().get(request.operationClass());
        if (info == null) {
            throw new IllegalArgumentException(
                "Unknown Operation: " + request.operationClass()
            );
        }

        Object input = request.input() == null || request.input().isNull()
            ? null
            : mapper.treeToValue(request.input(), info.inputType());

        return core.getRunExecutor().runRaw(
            info.type(),
            input,
            request.callerId()
        ).getId();
    }
}
