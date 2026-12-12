# Reset equivalence laboratory (not a release)
Base d74e2dbfa837ce3fa523846e12326031bcc89b38; branch lab/wake-reset-equivalence. This is a standalone native test using the pinned production CMake dependencies and unchanged model assets. The only engine header change is a macro-guarded friend for test access. Production JNI and APK code paths are unchanged. No APK is built by the lab workflow.

The candidate resets the existing TFLM interpreter, frontend, stride, decision history and diagnostic fields. A fresh interpreter is the oracle. Both receive identical deterministic PCM blocks of 160 samples. Fourteen cycles per model include before first invocation, partial stride, dirty state, repeated reuse and a simulated post-hit decision reset (not a real spoken hit). Compare raw UINT8, sliding mean, hit flag, stride phase, and cooldown diagnostics. Confirm inference count and constant reported TFLM arena usage. A negative control deliberately omits interpreter reset and must show at least one divergent raw output; otherwise the experiment is inconclusive, not a pass. Raw output variety is required. The PCM patterns are synthetic; no claim about real wake sensitivity, false positives, frontend adaptation minimum or full process heap usage. Timings are descriptive, not device performance from emulation.

Two jobs: Linux ARMv7 hard-float GCC under QEMU (same algorithm and pinned libraries, not Android ABI); Android armeabi-v7a NDK 27.1 executable with production-compatible platform 27, for a real device test via adb shell. No APK installation, root, microphone or network needed at runtime. Artifact reset-android-armv7 contains executable and both existing models; copy into /data/local/tmp/friday-reset-lab, chmod executable, execute with model paths, remove only that temporary directory when finished. Do not copy proprietary binaries. Android build success alone does not establish runtime equivalence.

The test does not change the 100-inference rearm. Warm-up sensitivity and false-wake tests require controlled speech examples or physical device trials. Only promote reset after numerical equivalence on target; maintain recreate fallback. If any test fails, diagnose rather than changing tolerances or skipping a model. Production alpha-0.4.2 stays unchanged.


## Physical Lenovo result — 12 December 2026

User executed the Android ARMv7 artifact (workflow 48983849269, artifact 16620738681, commit fae424e5bfc3a8122d17bf4e7101ba801963723c) directly via adb shell on Lenovo Smart Clock 2, using the supplied model files. Reported pointer_bits=32. Android compile succeeded; separate ARM Linux/QEMU compile failed, so no emulation result is claimed.

| Model | Cycles | Equal inferences | Distinct raw outputs | Negative-control differences | Synthetic hits | Arena bytes | Mean reset (us) | Mean create (us) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Friday | 14 | 2786 | 4 | 13 | 0 | 19528 | 106 | 1659 |
| Nabu | 14 | 2786 | 6 | 19 | 0 | 18392 | 62 | 1592 |

Every cycle reported 199 equal inferences; prime_blocks sequence 0,3,4,5,101,303,602,1,2,37,407,507,900,23. Final output: `PASS reset equivalence; synthetic PCM only`. Total 5572 equal inferences and zero reported divergence. The deliberate incomplete-reset control produced differences in both models. This establishes equivalence on tested synthetic sequences on the target, including repeated reuse, not general proof for every PCM or a measurement of speech detection accuracy. Reported arena usage stayed constant; total heap stability is not established. Reset is about 15.7x/25.7x faster than engine construction in this microbenchmark, not 15x/25x faster wake activation. Existing 100-inference gate was unchanged; eliminating allocation alone saves roughly 1.5 ms, not the approximately 3 seconds of rearm. Synthetic hits=0, so no real positive speech trigger was tested. Do not select a shorter warm-up solely from this PASS.

Next step: use the validated reset path as candidate for 0.4.3 with error-status check and recreate fallback, preserving epoch, mute and freshness safeguards. Separately test warm-up/decision gates with controlled spoken positives and negatives, comparing identical audio across conditions. No production code, APK, or firmware changed by this documentation update.
