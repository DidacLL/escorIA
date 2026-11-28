package escoria.proof.callable.families;

import escoria.proof.callable.api.OperationCall;
import java.util.Optional;

public interface ChooseText
        extends OperationCall<TextChoiceRequest, Optional<String>> {}
