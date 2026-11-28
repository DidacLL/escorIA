package escoria.proof.callable.families;

import java.util.List;

public record TextChoiceRequest(List<String> candidates, String criterion) {}
