package escoria.core.semantic;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextInput;

import java.util.List;
import java.util.Objects;

/** Standalone text representation Operations (represent.lexical, represent.e5). */
final class TextRepresentations {
    private TextRepresentations() {}

    static final class Lexical extends Operation<TextInput, SparseText> {
        Lexical(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected SparseText execute(TextInput input) {
            Objects.requireNonNull(input, "input");
            return new SparseText(List.copyOf(LexicalText.distinctTokens(input.text())));
        }
    }

    static final class E5 extends Operation<EncodeTextRequest, DenseText> {
        private final E5Encoder e5;

        E5(RuntimeBindings bindings, E5Encoder e5) {
            super(bindings);
            this.e5 = Objects.requireNonNull(e5, "e5");
        }

        @Override
        protected DenseText execute(EncodeTextRequest input) {
            Objects.requireNonNull(input, "input");
            float[] vector = e5.encode(input.text(), input.role());
            return new DenseText(input.role(), vector);
        }
    }
}
