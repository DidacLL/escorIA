# JavaFX desktop feasibility on Windows

[Issue #27](https://github.com/DidacLL/escorIA/issues/27) · [Plan #19](https://github.com/DidacLL/escorIA/pull/19) · tested 28 November 2026

The Windows proof passed for plain Java text editing, a responsive dashboard with a waiting background interaction, and a transparent companion with live opacity and topmost controls. The companion's transparent scene and root both need to allow the desktop beneath it to show through.

## Reproduce

Use an interactive Windows desktop with at least 880 × 440 logical pixels available on the primary display, a Java 25 JDK, and a [Gluon JavaFX 25.0.5.1 Windows x64 SDK](https://download2.gluonhq.com/openjfx/25.0.5.1/openjfx-25.0.5.1_windows-x64_bin-sdk.zip). The tested SDK ZIP SHA-256 was `155946983c989d427a32f5cb026f74f777dd3f573a14e8a3232a2d4954bcc021`.

From this folder in PowerShell, substitute the paths to the JDK and the extracted SDK's `lib` directory.

```powershell
.\run.ps1 -JavaHome 'C:\path\to\jdk-25' -JavaFxLib 'C:\path\to\javafx-sdk-25.0.5.1\lib'
```

The script invokes `javac --module-path <lib> --add-modules javafx.controls` and starts two `javaw` processes with those modules and `--enable-native-access=javafx.graphics`. The first shows the blue reference window. The second shows the dashboard and red companion swatch. Leave them at their initial positions so the screen probes remain inside both windows. Close the dashboard and reference after testing. The script prints the scratch directory that contains the saved body and each process's stdout and stderr.

- Click **Start mock work** and wait for **Pending: continue?**. Append `// edited on Windows - café` on the third editor line and click **Save**. Append ` UNSAVED`, then click **Reopen**. Click **Release other work** while the question is still visible, then **Reply yes**.
- Click **Sample overlap** in the reference window to give it focus and sample the visible desktop after 350 ms. Sample once with topmost off, then enable **Always on top** in the dashboard and sample again. With topmost still enabled, click the transparent area immediately to the left of the red swatch, then click the swatch. Set **50% opacity**, sample again, restore **100% opacity** and sample again. Turn **Always on top** off and take the final sample.

## Dashboard editing and interaction

**Passed.** Windows keyboard input edited the multiline Java method body. Saving wrote 57 UTF-8 bytes, and reopening restored the three saved lines, including `café`, after an unsaved edit. Switching focus, typing, saving and reopening all worked while the question was pending. The virtual thread requesting the reply dispatched the question with `Platform.runLater`. The second virtual thread completed while the question remained pending. The original waiting virtual thread then logged receipt of the dashboard's `yes` reply.

The proof uses a tiny local file and in-process futures to exercise the JavaFX client behavior. The application still needs its off-thread IPC, save/reopen through the core, and packaged end-to-end interaction verification. No responsiveness under CPU load or large-file editing was measured.

## Companion transparency and stacking

**Passed.** JavaFX sampled the actual desktop at two coordinates while the separate reference window had focus. The background was `#204080` and the companion's swatch was `#e04020`.

| Condition | Transparent area | Swatch position |
| --- | --- | --- |
| Topmost off, 100% opacity | `#204080` | `#204080` |
| Topmost on, 100% opacity | `#204080` | `#e04020` |
| Topmost on, 50% opacity | `#204080` | `#804050` |
| Topmost on, restored to 100% opacity | `#204080` | `#e04020` |
| Topmost off again, 100% opacity | `#204080` | `#204080` |

At 100% opacity with topmost enabled, Windows delivered a click at a fully transparent point to the reference process and a click on the painted swatch to the companion. The proof used an independent, unowned `StageStyle.TRANSPARENT` stage, `Color.TRANSPARENT` for the scene fill, an explicitly transparent root background, `Stage.setOpacity` and `Stage.setAlwaysOnTop`. Window hit testing at partial opacity and more complex shapes remain untested.

## Environment and evidence limits

- Windows 10 Pro 22H2 x64, build 19045.7846, Temurin HotSpot `25.0.5.1+2-LTS` and JavaFX `25.0.5.1+1`. The primary display's work area was 1920 × 1050 logical pixels at 100% scaling. Computer Use supplied Windows mouse and keyboard input and inspected both test windows. [Execution log](evidence.txt) records the samples and event order from the successful run. Both stderr files were empty.
- The first launch from the offline sandbox initialized JavaFX but exposed no proof windows to Computer Use. The successful launch ran on the interactive desktop. Adding the native-access flag addressed the OpenJDK warning about JavaFX loading native libraries.
- An early interactive run had a transparent stage and scene but left the root background at its default. The screen probe read `#f4f4f4` at the intended gap. Setting `-fx-background-color: transparent` on the root restored the reference blue through that area. Per-window captures could omit the overlapping companion, so the stacking result uses desktop pixels and the reference window's focus state.
- The run covers a normal foreground window, the tested primary display and two opacity settings. Other topmost windows, fullscreen or secure desktops, multiple monitors, different DPI settings, the packaged application, Linux and macOS were untested. The results support the selected Windows JavaFX direction within the measured conditions. Stage 2 still owns companion design.
