# Dashboard mechanism proofs

`DashboardProofs.java` exercises seven JavaFX 25 and `jdk.compiler` behaviors investigated while integrating `documentation/design/DASHBOARD.md`:

- **A (`A1`–`A2`):** JavaFX `TextArea` string handling (`LF`, `CRLF`, lone `CR`, tabs, non-BMP characters, `U+2028`/`U+0085`, `NUL`/`BEL`/`FF`) and UTF-16 `selectRange`/`getLength` indexing.
- **B (`B1`–`B8`):** `javax.tools.Diagnostic` offsets mapped into a generated `Routine` body (`LF`, `CRLF`+tabs+emoji, lone `CR`, missing semicolon, `javac` tab column expansion, unbalanced braces outside the body, and owner-trust early `execute` closure).
- **C (`C1`–`C5`):** child-`URLClassLoader` Routine loading while an earlier call is in flight, plus failed-edit registry isolation (informing optional in-process reload if later chosen alongside baseline core restart).
- **D (`D1`–`D2`):** `TableView.sort()` in-place backing-list mutation versus `SortedList` order preservation.
- **E (`E1`–`E7`):** JavaFX control-character paste/normalization probes and lossless JSON-escaped string round-tripping (`DASHBOARD.md` uses standard `TextField`/`TextArea` controls plus JSON-escaped Raw JSON view rather than custom paste subclasses).
- **F (`F1`–`F3`):** virtualized `TreeTableView` (`fixedCellSize = 26.0`) with 1,220 call nodes, 24 unloaded/missing-parent nodes, and `ConcurrentLinkedQueue` + `AtomicBoolean` off-FX coalescing across 1,200 concurrent background updates from 4 threads.
- **G (`G1`–`G3`):** `ImageView` (`preserveRatio = true`) `StackPane` `snapToPixel` `0.5 px` analytical drift versus exact `< 1e-6 px` OCR box alignment via `imageView.getBoundsInParent()` across letterboxing and partial previews; plus non-normalizing `TextFormatter<String>` versus `TextFormatter<BigDecimal>.setText`.

Run on Windows with Temurin JDK 25 and an extracted OpenJFX 25 SDK (here Gluon `openjfx-25.0.5.1_windows-x64_bin-sdk.zip`, SHA-256 `155946983c989d427a32f5cb026f74f777dd3f573a14e8a3232a2d4954bcc021`):

```powershell
$jdk = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot\bin'
$sdk = '<javafx-sdk>\lib'
$out = Join-Path $env:TEMP 'escoria-dashboard-proof-classes'
New-Item -ItemType Directory -Force $out | Out-Null
& "$jdk\javac.exe" --release 25 -Xlint:all --module-path $sdk --add-modules javafx.controls -d $out DashboardProofs.java
& "$jdk\java.exe" --module-path $sdk --add-modules javafx.controls --enable-native-access=javafx.graphics -cp $out escoria.DashboardProofs
```

Exit code `0` and `ALL CHECKS PASSED` (34 checks) indicate success. `evidence.txt` records the executed Windows 10 output. These verify isolated JavaFX/compiler/classloader behaviors, not a packaged end-to-end application.
