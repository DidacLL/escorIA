package escoria.proofs.cp1;

import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import java.util.Locale;

public final class DiagnosticMapping {

    public enum DiagnosticScope {
        BODY,
        GENERATED_WRAPPER,
        LOAD_VALIDATION
    }

    public record GeneratedUnit(
            String packageName,
            String className,
            String fullSource,
            String executeBody,
            int bodyStartLine,
            int bodyEndLine,
            int bodyIndentWidth,
            int bodyStartCharOffset,
            int bodyEndCharOffset
    ) {
        public String fqcn() {
            return packageName + "." + className;
        }
    }

    public record MappedDiagnostic(
            String severity,
            DiagnosticScope scope,
            String code,
            String message,
            Integer bodyLine,
            Integer bodyColumn,
            Integer bodyStartOffset,
            Integer bodyEndOffset,
            Integer generatedLine,
            Integer generatedColumn
    ) {
        public String locationLabel() {
            if (scope == DiagnosticScope.BODY && bodyLine != null) {
                return "L" + bodyLine + ":C" + (bodyColumn != null ? bodyColumn : 1);
            }
            if (generatedLine != null) {
                return "Gen L" + generatedLine + ":C" + (generatedColumn != null ? generatedColumn : 1);
            }
            return scope.name();
        }
    }

    private DiagnosticMapping() {
    }

    public static MappedDiagnostic map(Diagnostic<? extends JavaFileObject> diagnostic, GeneratedUnit unit) {
        String severity = switch (diagnostic.getKind()) {
            case ERROR -> "ERROR";
            case WARNING -> "WARNING";
            case MANDATORY_WARNING -> "MANDATORY_WARNING";
            case NOTE -> "NOTE";
            case OTHER -> "OTHER";
        };
        String code = diagnostic.getCode();
        String message = diagnostic.getMessage(Locale.ENGLISH);

        long rawLine = diagnostic.getLineNumber();
        long rawCol = diagnostic.getColumnNumber();
        Integer genLine = (rawLine == Diagnostic.NOPOS) ? null : (int) rawLine;
        Integer genCol = (rawCol == Diagnostic.NOPOS) ? null : (int) rawCol;

        if (genLine != null && genLine >= unit.bodyStartLine() && genLine <= unit.bodyEndLine()) {
            int bodyLine = genLine - unit.bodyStartLine() + 1;
            int bodyColumn = genCol != null ? Math.max(1, genCol - unit.bodyIndentWidth()) : 1;

            long startPos = diagnostic.getStartPosition();
            long endPos = diagnostic.getEndPosition();
            Integer bodyStartOffset = null;
            Integer bodyEndOffset = null;

            if (startPos != Diagnostic.NOPOS
                    && startPos >= unit.bodyStartCharOffset()
                    && startPos <= unit.bodyEndCharOffset()) {
                int relStart = (int) (startPos - unit.bodyStartCharOffset());
                int relEnd;
                if (endPos != Diagnostic.NOPOS && endPos >= startPos) {
                    relEnd = (int) Math.min(unit.executeBody().length(), endPos - unit.bodyStartCharOffset());
                } else {
                    relEnd = Math.min(unit.executeBody().length(), relStart + 1);
                }
                if (relEnd <= relStart && relStart < unit.executeBody().length()) {
                    relEnd = relStart + 1;
                }
                bodyStartOffset = relStart;
                bodyEndOffset = relEnd;
            }

            return new MappedDiagnostic(
                    severity,
                    DiagnosticScope.BODY,
                    code,
                    message,
                    bodyLine,
                    bodyColumn,
                    bodyStartOffset,
                    bodyEndOffset,
                    genLine,
                    genCol
            );
        }

        return new MappedDiagnostic(
                severity,
                DiagnosticScope.GENERATED_WRAPPER,
                code,
                message,
                null,
                null,
                null,
                null,
                genLine,
                genCol
        );
    }
}
