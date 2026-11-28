# Dashboard integration proofs

`DashboardProofs.java` checks four mechanisms the integrated dashboard design relies on (section 14 of `documentation/design/DASHBOARD.md`): JavaFX `TextArea` fidelity (A), javac diagnostic offsets mapped into a Routine body (B), reload with a fresh class loader (C), and `TableView` sorting versus submitted order (D). It uses only the JDK and the JavaFX SDK; no network access.

Run (Windows, JDK 25 and an extracted JavaFX 25 SDK; here Gluon `openjfx-25.0.5.1_windows-x64_bin-sdk.zip`, SHA-256 `155946983c989d427a32f5cb026f74f777dd3f573a14e8a3232a2d4954bcc021`):

```powershell
$jdk = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot\bin'
$sdk = '<javafx-sdk>\lib'
$out = Join-Path $env:TEMP 'escoria-dashboard-proof-classes'
New-Item -ItemType Directory -Force $out | Out-Null
& "$jdk\javac.exe" --release 25 -Xlint:all --module-path $sdk --add-modules javafx.controls -d $out DashboardProofs.java
& "$jdk\java.exe" --module-path $sdk --add-modules javafx.controls --enable-native-access=javafx.graphics -cp $out escoria.DashboardProofs
```

Exit code 0 and `ALL CHECKS PASSED` mean success. `evidence.txt` is the output of the recorded run (Windows 10, Temurin 25.0.5.1, JavaFX 25.0.5.1). The proof is not a dashboard prototype and measures no production Routine, packaged build or UI responsiveness.
