package org.escoria.core;

import java.util.UUID;

/** Snapshot of one execution. A successful null result is available and distinct from an unavailable value. */
public record Run(UUID id, String operationClass, Object input, boolean inputAvailable,
                  String state, Object result, boolean resultAvailable, String failure,
                  UUID parentId, int invocationOrder, boolean resumable) {}
