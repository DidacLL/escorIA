package escoria.core;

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

import escoria.protocol.CreateTriggerRequest;
import escoria.protocol.DeclaredEventDTO;
import escoria.protocol.EventEmissionDTO;
import escoria.protocol.FamilyDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.InputHint;
import escoria.protocol.FireTriggerRequest;
import escoria.protocol.NotificationResponse;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunRequest;
import escoria.protocol.RunSummary;
import escoria.protocol.TriggerDTO;
import escoria.protocol.TriggerEnableRequest;
import escoria.protocol.TriggerTypeDTO;
import escoria.protocol.TypeDTO;
import escoria.protocol.UpdateTriggerRequest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Process-boundary request dispatcher for {@link CoreServer}.
 *
 * <p>Adapts incoming JSON {@link Request}s to {@link Core}, {@link RunExecutor}, {@link Database}
 * and {@link RoutineAuthoring}, keeping transport and JSON concerns out of {@code Core}. All JSON
 * conversion here runs on socket worker threads, never on Operation execution threads.
 */
public class CoreEndpoints {

    private static final ObjectMapper MAPPER =
        JsonMapper.builder().build();

    private final Core core;

    private volatile List<OperationDTO> cachedOperations;
    private volatile List<FamilyDTO> cachedFamilies;
    private volatile List<TriggerTypeDTO> cachedTriggerTypes;

    public CoreEndpoints(Core core) {
        this.core = core;
    }

    /** Dispatches one protocol request by method name and wraps either the result or error string. */
    public Response handle(Request request) {
        try {
            Object result = switch (request.method()) {
                case "run" -> run(
                    MAPPER.treeToValue(
                        request.arguments(),
                        RunRequest.class
                    )
                );

                case "getRun" -> getRun(
                    MAPPER.treeToValue(request.arguments(), UUID.class)
                );

                case "stopRun" -> core.stopRun(
                    MAPPER.treeToValue(request.arguments(), UUID.class)
                );

                case "getSessionRunSummaries" -> getSessionRunSummaries(summaryQuery(request.arguments()));
                case "getActiveRunSummaries" -> core.getRunExecutor().getActiveSummaries();
                case "getSessionRunSummaryUpdates" -> core.getRunExecutor()
                    .getSessionSummaryUpdates(request.arguments().asLong());
                case "getRecentSessionRunSummaries" -> core.getRunExecutor()
                    .getRecentSessionSummaries(request.arguments().asInt());

                case "getRunSummaries" -> getRunSummaries(summaryQuery(request.arguments()));

                case Request.PING -> true;

                case "getOperations" -> getOperations();

                case "getFamilies" -> getFamilies();

                case "getSystemResources" -> core.getSystemResources();

                case "getRoutines" -> core.getRoutineAuthoring().list();

                case "saveRoutine" -> {
                    core.getRoutineAuthoring().save(MAPPER.treeToValue(request.arguments(), RoutineSource.class));
                    yield null;
                }

                case "compileRoutine" -> core.getRoutineAuthoring()
                    .compile(MAPPER.treeToValue(request.arguments(), RoutineSource.class));

                case "deleteRoutine" -> {
                    core.getRoutineAuthoring().delete(MAPPER.treeToValue(request.arguments(), String.class));
                    yield null;
                }

                case "getNotifications" -> core.getNotifications();

                case "respondNotification" -> {
                    var reply = MAPPER.treeToValue(
                        request.arguments(), NotificationResponse.class
                    );
                    core.respondNotification(reply.id(), reply.answer());
                    yield null;
                }

                case "getTriggerTypes" -> getTriggerTypes();

                case "getTriggers" -> getTriggers();

                case "createTrigger" -> createTrigger(
                    MAPPER.treeToValue(request.arguments(), CreateTriggerRequest.class)
                );

                case "updateTrigger" -> updateTrigger(
                    MAPPER.treeToValue(request.arguments(), UpdateTriggerRequest.class)
                );

                case "setTriggerEnabled" -> setTriggerEnabled(
                    MAPPER.treeToValue(request.arguments(), TriggerEnableRequest.class)
                );

                case "deleteTrigger" -> {
                    core.deleteTrigger(MAPPER.treeToValue(request.arguments(), UUID.class));
                    yield null;
                }

                case "declareEvent" -> {
                    var event = MAPPER.treeToValue(request.arguments(), DeclaredEventDTO.class);
                    core.declareEvent(event.name(), event.description());
                    yield null;
                }

                case "getDeclaredEvents" -> getDeclaredEvents();

                case "emitEvent" -> emitEvent(
                    MAPPER.treeToValue(request.arguments(), EventEmissionDTO.class)
                );

                case "fireTrigger" -> fireTrigger(
                    MAPPER.treeToValue(request.arguments(), FireTriggerRequest.class)
                );

                case Request.STOP -> {
                    // CoreServer initiates shutdown after writing this process identity.
                    yield ProcessHandle.current().pid();
                }

                default -> throw new IllegalArgumentException(
                    "Unknown method: " + request.method()
                );
            };

            return new Response(
                MAPPER.valueToTree(result),
                null
            );

        } catch (Exception exception) {
            return new Response(null, exception.toString());
        }
    }

    private List<OperationDTO> getOperations() {
        List<OperationDTO> cached = cachedOperations;
        if (cached == null) {
            var families = core.getFamilies().values();
            cached = core.getOperations().values().stream()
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
                        .toList(),
                    Operation.categoryOf(info.type()),
                    Operation.isAdvanced(info.type()),
                    Routine.class.isAssignableFrom(info.type())
                ))
                .sorted(Comparator.comparing(OperationDTO::className))
                .toList();
            cachedOperations = cached;
        }
        return cached;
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
                            describeType(component.getGenericType(), seen),
                            component.isAnnotationPresent(Describe.class)
                                ? component.getAnnotation(Describe.class).inputHint() : InputHint.NONE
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
        List<FamilyDTO> cached = cachedFamilies;
        if (cached == null) {
            cached = core.getFamilies().values().stream()
                .map(info -> new FamilyDTO(
                    info.type().getName(),
                    info.inputType().getCanonicalName(),
                    info.outputType().getCanonicalName()
                ))
                .sorted(Comparator.comparing(FamilyDTO::className))
                .toList();
            cachedFamilies = cached;
        }
        return cached;
    }

    /** Returns the active/in-memory Run when present, falling back to SQLite once persisted or for earlier sessions. */
    private RunDTO getRun(UUID id) {
        var run = core.getRunExecutor().getRun(id);
        return run != null
            ? toDTO(run)
            : core.getDatabase().getRun(id);
    }

    private record SummaryQuery(String callerId, Integer limit) {
        int maxResults() { return limit == null || limit < 0 ? Integer.MAX_VALUE : limit; }
        boolean includes(RunSummary summary) { return callerId == null || callerId.equals(summary.callerId()); }
    }

    private static SummaryQuery summaryQuery(JsonNode arguments) {
        if (arguments == null || arguments.isNull()) return new SummaryQuery(null, null);
        var query = MAPPER.treeToValue(arguments, SummaryQuery.class);
        return new SummaryQuery(query.callerId() == null || query.callerId().isBlank() ? null : query.callerId(),
            query.limit());
    }

    private static List<RunSummary> newest(Collection<RunSummary> summaries, SummaryQuery query) {
        return summaries.stream().filter(query::includes)
            .sorted(Comparator.comparing(RunSummary::startedAt, Comparator.nullsFirst(Comparator.reverseOrder())))
            .limit(query.maxResults()).toList();
    }

    /** Returns session summaries, optionally filtered and bounded, without hitting SQLite. */
    private List<RunSummary> getSessionRunSummaries(SummaryQuery query) {
        if (query.maxResults() == 0) return List.of();
        return newest(core.getRunExecutor().getSessionSummaries(), query);
    }

    /** Merges bounded recorded and fresher in-memory summaries, newest first. */
    private List<RunSummary> getRunSummaries(SummaryQuery query) {
        if (query.maxResults() == 0) return List.of();
        var byId = new LinkedHashMap<UUID, RunSummary>();
        for (var recorded : core.getDatabase().getRunSummaries(query.callerId(), query.maxResults())) {
            byId.put(recorded.id(), recorded);
        }
        for (var summary : core.getRunExecutor().getSessionSummaries()) {
            if (query.includes(summary)) byId.put(summary.id(), summary);
        }
        return newest(byId.values(), query);
    }

    /** Converts an in-memory Run to its wire DTO on the socket thread (never on the Run thread). */
    private RunDTO toDTO(Run run) {
        // Read finishedAt first (volatile) so happens-before guarantees output, exception and startedAt are visible.
        // Suppress output/failure while finishedAt is still null so snapshots are never torn.
        var finishedAt = run.getFinishedAt();
        var startedAt = run.getStartedAt();
        var input = run.getRecordedInput();
        var output = finishedAt == null ? null : run.getRecordedOutput();
        var failure = finishedAt == null ? null : run.getException();
        var checkpoint = run.getCheckpoint();

        return new RunDTO(
            run.getId(),
            run.getCallerId(),
            run.getOperation().getClass().getName(),
            input == null ? null : MAPPER.valueToTree(input),
            run.getRecordedIntermediateOutputs().stream()
                .map(value -> MAPPER.<JsonNode>valueToTree(value))
                .toList(),
            failure == null && output != null ? MAPPER.valueToTree(output) : null,
            startedAt,
            finishedAt,
            failure == null ? null : failure.toString(),
            checkpoint == null ? null : MAPPER.valueToTree(checkpoint)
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
            : MAPPER.treeToValue(request.input(), info.inputType());

        return core.getRunExecutor().runRaw(
            info.type(),
            input,
            request.callerId()
        ).getId();
    }

    private List<TriggerTypeDTO> getTriggerTypes() {
        List<TriggerTypeDTO> cached = cachedTriggerTypes;
        if (cached == null) {
            cached = core.getTriggerTypes().values().stream()
                .map(info -> new TriggerTypeDTO(
                    info.type().getName(),
                    Operation.titleOf(info.type()),
                    Operation.descriptionOf(info.type()),
                    describeType(info.configType(), new HashSet<>())
                ))
                .sorted(Comparator.comparing(TriggerTypeDTO::className))
                .toList();
            cachedTriggerTypes = cached;
        }
        return cached;
    }

    private List<TriggerDTO> getTriggers() {
        return core.getDatabase().listTriggerRows().stream()
            .map(this::toStoredTriggerDTO)
            .toList();
    }

    private TriggerDTO createTrigger(CreateTriggerRequest request) {
        var triggerInfo = core.getTriggerTypes().get(request.triggerClass());
        if (triggerInfo == null) {
            throw new IllegalArgumentException("Unknown Trigger type: " + request.triggerClass());
        }
        var opInfo = core.getOperations().get(request.operationClass());
        if (opInfo == null) {
            throw new IllegalArgumentException("Unknown Operation: " + request.operationClass());
        }

        Object input = decodeNode(request.input(), opInfo.inputType());
        Object config = decodeNode(request.config(), triggerInfo.configType());

        return toTriggerDTO(core.createTrigger(
            request.triggerClass(),
            request.name(),
            request.operationClass(),
            input,
            config,
            request.enabled()
        ));
    }

    private TriggerDTO updateTrigger(UpdateTriggerRequest request) {
        var existing = core.getDatabase().getTriggerRow(request.id());
        if (existing == null) {
            throw new IllegalArgumentException("Unknown Trigger: " + request.id());
        }
        var triggerInfo = core.getTriggerTypes().get(existing.triggerClass());
        if (triggerInfo == null) {
            throw new IllegalArgumentException("Unknown Trigger type: " + existing.triggerClass());
        }
        var opInfo = core.getOperations().get(request.operationClass());
        if (opInfo == null) {
            throw new IllegalArgumentException("Unknown Operation: " + request.operationClass());
        }

        Object input = decodeNode(request.input(), opInfo.inputType());
        Object config = decodeNode(request.config(), triggerInfo.configType());

        return toTriggerDTO(core.updateTrigger(
            request.id(),
            request.name(),
            request.operationClass(),
            input,
            config,
            request.enabled()
        ));
    }

    private TriggerDTO setTriggerEnabled(TriggerEnableRequest request) {
        Trigger updated = core.setTriggerEnabled(request.id(), request.enabled());
        if (updated != null) {
            return toTriggerDTO(updated);
        }
        var stored = core.getDatabase().getTriggerRow(request.id());
        if (stored == null) {
            throw new IllegalArgumentException("Unknown Trigger: " + request.id());
        }
        return toStoredTriggerDTO(stored);
    }

    private List<DeclaredEventDTO> getDeclaredEvents() {
        return core.getDeclaredEvents().stream()
            .map(event -> new DeclaredEventDTO(event.name(), event.description()))
            .toList();
    }

    private List<UUID> emitEvent(EventEmissionDTO request) {
        if (request.payload() == null || request.payload().isNull()) {
            return core.emitEvent(request.eventName(), null);
        }
        return core.emitEventPayload(request.eventName(), new JsonEventPayload(request.payload(), MAPPER));
    }

    private UUID fireTrigger(FireTriggerRequest request) {
        if (request.payload() == null || request.payload().isNull()) {
            return core.fireTrigger(request.id(), null);
        }
        if (request.payload().isString()) {
            return core.fireTrigger(request.id(), request.payload().asString());
        }
        return core.fireTriggerPayload(request.id(), new JsonEventPayload(request.payload(), MAPPER));
    }

    private Object decodeNode(JsonNode node, Class<?> targetType) {
        if (node == null || node.isNull() || targetType == null || targetType == Void.class) {
            return null;
        }
        return MAPPER.treeToValue(node, targetType);
    }

    private TriggerDTO toStoredTriggerDTO(Database.TriggerRow stored) {
        // Unavailable class/configuration can be inspected, repaired or deleted using its persisted
        // configuration. The actual live state is disabled unless a real Trigger was instantiated.
        Trigger live = core.getTrigger(stored.id());
        return new TriggerDTO(stored.id(), stored.triggerClass(), stored.name(), stored.operationClass(),
            readStoredJson(stored.inputJson()), readStoredJson(stored.configJson()),
            live != null && live.isEnabled());
    }

    private JsonNode readStoredJson(String json) {
        if (json == null) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (RuntimeException invalid) {
            // Preserve a malformed stored value for inspection; never activate it as typed input.
            return MAPPER.valueToTree(json);
        }
    }

    private TriggerDTO toTriggerDTO(Trigger trigger) {
        return new TriggerDTO(
            trigger.getId(),
            trigger.getClass().getName(),
            trigger.getName(),
            trigger.getOperationClass().getName(),
            trigger.getInput() == null ? null : MAPPER.valueToTree(trigger.getInput()),
            trigger.getConfig() == null ? null : MAPPER.valueToTree(trigger.getConfig()),
            trigger.isEnabled()
        );
    }

    private record JsonEventPayload(JsonNode node, ObjectMapper mapper) implements EventPayload {
        @Override
        public boolean isObject() {
            return node.isObject();
        }

        @Override
        public Set<String> fieldNames() {
            if (!node.isObject()) {
                return Set.of();
            }
            return Set.copyOf(node.propertyNames());
        }

        @Override
        public Object decodeField(String name, Type targetType) {
            JsonNode field = node.get(name);
            if (field == null || field.isNull()) {
                return null;
            }
            if (targetType == String.class && !field.isString()) {
                throw new IllegalArgumentException("Event field '" + name + "' must contain text");
            }
            return mapper.treeToValue(field, mapper.constructType(targetType));
        }

        @Override
        public Object decodeAs(Class<?> targetType) {
            if (targetType == String.class && !node.isString()) {
                throw new IllegalArgumentException("Operation text input requires a text event payload");
            }
            return mapper.treeToValue(node, targetType);
        }
    }
}
