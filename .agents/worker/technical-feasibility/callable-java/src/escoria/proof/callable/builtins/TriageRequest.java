package escoria.proof.callable.builtins;

import java.util.List;

public record TriageRequest(List<String> candidates, String criterion, String referenceText) {}
