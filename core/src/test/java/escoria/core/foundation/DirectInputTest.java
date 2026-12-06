package escoria.core.foundation;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.learning.NbLabel;
import escoria.callable.learning.Observations;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.SparseRetrievalRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.text.LineForm;
import escoria.callable.text.LineFormatRequest;
import escoria.core.DirectInput;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirectInputTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Test
    void preservesOptionalEmptyFromNullWhileRejectingNullElementsInCollectionsAndMaps() throws IOException {
        ObjectNode choiceArgs = wrapInput(JSON.objectNode().putNull("selectedId"));
        ChoiceResult choice = (ChoiceResult) DirectInput.acquire(ChoiceResult.class, choiceArgs);
        assertEquals(Optional.empty(), choice.selectedId());

        ObjectNode nullAliasArgs = wrapInput(JSON.objectNode()
                .put("id", "c1")
                .put("text", "Firefox")
                .set("aliases", JSON.arrayNode().addNull()));
        assertThrows(IllegalArgumentException.class,
                () -> DirectInput.acquire(TextCandidate.class, nullAliasArgs));

        ObjectNode nullCandidateArgs = wrapInput(JSON.objectNode()
                .put("query", "firefox")
                .set("candidates", JSON.arrayNode().addNull()));
        assertThrows(IllegalArgumentException.class,
                () -> DirectInput.acquire(SelectionRequest.class, nullCandidateArgs));

        ObjectNode nullTermCountArgs = wrapInput(JSON.objectNode()
                .put("label", "invoice")
                .put("documentCount", 1)
                .set("termCounts", JSON.objectNode().putNull("invoice")));
        assertThrows(IllegalArgumentException.class,
                () -> DirectInput.acquire(NbLabel.class, nullTermCountArgs));

        ObjectNode nullObservationArgs = wrapInput(JSON.objectNode()
                .set("values", JSON.arrayNode().add("10").addNull()));
        assertThrows(IllegalArgumentException.class,
                () -> DirectInput.acquire(Observations.class, nullObservationArgs));

        ObjectNode nullDenseArgs = wrapInput(JSON.objectNode()
                .put("role", "QUERY")
                .set("values", JSON.arrayNode().addNull()));
        assertThrows(IllegalArgumentException.class,
                () -> DirectInput.acquire(DenseText.class, nullDenseArgs));

        ObjectNode missingSparseQueryArgs = wrapInput(JSON.objectNode()
                .putNull("query")
                .put("limit", 1)
                .set("collection", JSON.arrayNode()));
        assertThrows(IllegalArgumentException.class,
                () -> DirectInput.acquire(SparseRetrievalRequest.class, missingSparseQueryArgs));
    }

    @Test
    void enforcesPlainDecimalStringsEnumsAndNoPrimitiveCoercion() throws IOException {
        ObjectNode validObs = wrapInput(JSON.objectNode()
                .set("values", JSON.arrayNode().add("10.50").add("-2")));
        Observations parsed = (Observations) DirectInput.acquire(Observations.class, validObs);
        assertEquals(0, new BigDecimal("10.50").compareTo(parsed.values().get(0)));

        assertThrows(IllegalArgumentException.class, () -> DirectInput.acquire(
                Observations.class,
                wrapInput(JSON.objectNode().set("values", JSON.arrayNode().add("1e2")))));
        assertThrows(IllegalArgumentException.class, () -> DirectInput.acquire(
                Observations.class,
                wrapInput(JSON.objectNode().set("values", JSON.arrayNode().add(10)))));

        LineFormatRequest validLine = (LineFormatRequest) DirectInput.acquire(
                LineFormatRequest.class,
                wrapInput(JSON.objectNode().put("text", "a\nb").put("form", "BULLETS")));
        assertEquals(LineForm.BULLETS, validLine.form());

        assertThrows(IllegalArgumentException.class, () -> DirectInput.acquire(
                LineFormatRequest.class,
                wrapInput(JSON.objectNode().put("text", "a").put("form", "UNKNOWN"))));
        assertThrows(IllegalArgumentException.class, () -> DirectInput.acquire(
                DenseText.class,
                wrapInput(JSON.objectNode().put("role", E5Role.QUERY.name()).set("values", JSON.arrayNode().add("1.0")))));
        assertTrue(validLine.text().contains("a"));
    }

    private static ObjectNode wrapInput(ObjectNode input) {
        return JSON.objectNode().set("input", input);
    }
}
