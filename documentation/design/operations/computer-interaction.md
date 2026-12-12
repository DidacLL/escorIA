# Computer and owner interaction

Routines and built-ins use ordinary Java and OS facilities directly: Desktop, Clipboard, Robot, ImageIO, ProcessBuilder, ProcessHandle, Files and existing libraries or programs. Do not expose a parallel API for these facilities. Ordinary helper methods can concentrate a platform-specific implementation where useful. An independently useful platform integration can be exposed deliberately when a real contribution warrants it; discovery, dispatch and actual OS effects must not be confused.

The owner-input capability is a genuine application boundary: the caller supplies the question and receives the owner's answer while other work can continue. Use a simple String input and result through the existing resident interaction facility. Choice presentation and interpretation can use ordinary software or a separately useful callable where appropriate; no mandatory second owner-choice wrapper. Do not impose an extra confirmation or clipboard-preservation policy. The owner can write the actual behaviour in a Routine.

An image is an ordinary BufferedImage; a recording may be supplied by an ordinary Path or suitable audio value. Acquisition is ordinary code and not a prerequisite Operation. Platform-specific integration belongs in its actual implementation, not in the common callable mechanism.

Verify the owner question reaches the correct originating execution across detachment, and independent work continues. Verify actual OS functionality used by the application or Routines with the relevant platform. No mandatory catalogue of OS wrappers or separate acceptance cases for every JDK method.
