package escoria.routines;

import java.util.function.Consumer;
import java.util.logging.Logger;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.core.Run;
import escoria.families.TextMatch;

/**
 * Shipped {@link Routine} demonstrating composition, {@link Core#notifyOwner(String)},
 * {@link Core#askOwner(String)}, and {@link TextMatch} family selection.
 */
public class InteractiveMatchRoutine extends Routine<TextMatch.Input, TextMatch.Result> implements TextMatch {

    private static final Logger logger = Logger.getLogger(InteractiveMatchRoutine.class.getName());

    public InteractiveMatchRoutine(Core core) {
        super(core);
    }

    @Override
    public TextMatch.Result execute(TextMatch.Input input, Consumer<TextMatch.Result> output) {
        core.notifyOwner("InteractiveMatchRoutine started — waiting for strategy choice.");

        String choice = core.askOwner("Choose TextMatch strategy (regex or literal):");
        boolean useRegex = choice != null && choice.strip().equalsIgnoreCase("regex");

        logger.info("InteractiveMatchRoutine selected: " + (useRegex ? "regex (best)" : "literal (fastest)"));

        Run run = useRegex
            ? core.run(TextMatch.best(core), input)
            : core.run(TextMatch.fastest(), input);

        return run.await();
    }
}
