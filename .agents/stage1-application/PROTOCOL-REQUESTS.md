# Core–Dashboard protocol requests

This document coordinates parallel development of the
Core, shared protocol and Dashboard.

The Dashboard is an independent interaction surface.
escorIA operates independently of its presence and lifecycle.

Record consumer needs here when the existing protocol
does not provide sufficient information or functionality.

Requests are proposals, not architectural decisions.
The Core contributor evaluates them against the accepted
design and actual implementation.

## Pending

### PRQ-001 — Operation input structure

Requested by: Dashboard

Need:
Construct input controls corresponding to an Operation's
actual Java input type.

Current contract:
OperationDTO exposes canonical input and output type names.

Open question:
How should the Dashboard obtain the structure of input
types, particularly Java records, through the protocol?

Resolution: Pending discussion.

## Accepted

## Implemented

## Rejected or superseded
