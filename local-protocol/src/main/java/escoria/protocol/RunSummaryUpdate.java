package escoria.protocol;

import java.util.List;

/**
 * Latest per-Run summaries changed after a session observation revision.
 * Start with revision zero, and reset the cursor on reconnect.
 */
public record RunSummaryUpdate(long revision, List<RunSummary> summaries) {}
