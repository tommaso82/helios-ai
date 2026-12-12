# Unified wake laboratory — 2026-12-12

Separate Android package pl.mateusz.helios.wakelab, branch lab/wake-unified, derived from alpha-0.4.2 (d74e2db). No Internet permission, no background service, no firmware change. Stop Friday using its normal UI before starting; keep Google stock active. Lab captures only while its activity is resumed. Mute transition or loss of microphone policy/route invalidates the stage. Voice PCM is kept in bounded memory only, not saved or sent; only numeric text reports are persisted. Max stage 20 x 7 seconds of 48k stereo (~27 MB). Cancel via button or leave activity. Allow RECORD_AUDIO then press the test again.

Core session: 20 single Hey Friday, 10 Okay Nabu, 5 paired Hey Friday, four 15s negative clips (two quiet, two ordinary speech, no wake phrase). Wait until ORA on screen and say the indicated phrase once. For pairs speak once at each ORA (first 3.5s, second after 1.5/2/2.5/3/3.5s respectively). Cue timing is approximate; delay measured from nominal cue, not independently annotated acoustic onset. No audible cue. Stage captures all clips before offline analysis; do not speak during analysis. A failed stage is labelled incomplete; no candidate thresholds should be chosen from incomplete samples. Negative exposure is 60s only and cannot certify long-term false wake rates.

Profiles session (optional separate button): 5 Hey Friday clips each at sources 7,1,6,9 AUTO and 7 AEC OFF; actual stream format, policy, route and effect control reported. Each profile necessarily records different utterances; do not treat as identical PCM. AEC OFF attempted only on own session; failure/no control skips profile, restore on teardown. Foreground-only capture cannot establish coexistence at stock clock; prior 0.4.2 physical evidence stands, further manual stock clock tests required. Source 7 AUTO remains reference. Profile tests do not alter Google settings.

Offline matrix uses exact stock-inspired StereoWakeFir, model assets and pinned TFLM. Raw UINT8 per invocation is exposed without automatic detector history reset. Pure JVM replay reproduces strict quantized threshold and 100 below-cutoff gate, compares arbitrary elapsed warm gate independently. Real ambient prehistory lengths 0/250/500/1000/1500/2000/2270/3000 ms, no-gate vs legacy, independent cold-start gate sweep. FIR itself remains preconditioned for cropped mono tests; these isolate neural/frontend warm-up, not cold HAL/FIR startup. Each baseline is also checked against the actual unmodified legacy hit logic on fresh engines; divergence invalidates the suite. Paired calls compare cooldown 0/250/500/600/1000/1500/3000ms with release 1/3/10 consecutive below-cutoff raw scores. Each accepted hit clears decision score history; alternative replay policies are experiments, not production selections. Compare exact reused reset vs fresh raw arrays on real PCM. Gap tests drop 20/60/100/200ms during phrase and compare retained state offline vs reset and post-gap-only decision (different evaluation origin, not direct latency comparison). No deployment of state retention across unknown gaps, mute or route changes.

Channels L/R/MIX and gain x1/x2/x4, threshold sweeps; same PCM for each offline condition. Clipping, RMS, correlation and estimated peak lag per capture stage; other model acts as negative control. Timestamp return status, accepted/rejected anchors, drift, nominal cadence and active sessions recorded. Stage PSS is sampled before and after analysis. Timing CPU/wall is offline trace cost, not real-time total application CPU, no hardware end-to-end latency if anchors missing. Test does not implement Gemini changes, hardware loopback access or permanent capture; later release separate. 

Retrieve only summary (Windows CMD): adb shell run-as pl.mateusz.helios.wakelab cat files/wake-lab-report.txt
Detailed rows: adb shell run-as pl.mateusz.helios.wakelab cat files/wake-lab-detail.tsv > wake-lab-detail.tsv
Report overwritten on each suite; save summary before running second suite. No PCM files exist. All UI instructions and prompts are local. Production 0.4.2 untouched. 

## Physical core result — 12 December 2026

User supplied full core summary from Lenovo: suite_complete=true; all 39 clips (20 Friday singles, 10 Nabu singles, 5 Friday pairs, 4 negatives); 869 trace calls, 123308ms trace CPU, 123820ms trace wall; 30 speech reset comparisons, zero divergences; 39 legacy replay/native hit parity checks, zero divergences. Production unaffected.

| Condition | Friday singles | Nabu singles |
|---|---:|---:|
| Reference legacy, full clip | 9/20 | 10/10 |
| No gate, every nominal prehistory (0/250/500/1000/1500/2000/2270/3000ms) | 9/20 | 10/10 |
| Legacy gate, 0ms prehistory | 0/20 | 0/10 |
| Legacy gate, 250ms prehistory | 0/20 | 0/10 |
| Legacy gate, 500ms prehistory | 1/20 | 1/10 |
| Legacy gate, 1000ms prehistory | 1/20 | 3/10 |
| Legacy gate, 1500ms prehistory | 9/20 | 8/10 |
| Legacy gate, >=2000ms prehistory | 9/20 | 10/10 |
| Cold elapsed gate 0 through 1500ms | 9/20 | 10/10 |
| Cold elapsed gate 2000ms | 8/20 | 9/10 |
| Cold elapsed gate 2270ms | 2/20 | 3/10 |
| Cold elapsed gate 3000ms | 0/20 | 0/10 |

Prehistory starts relative to screen cue, not annotated speech onset; reaction delay is included and FIR already conditioned. Counts alone do not prove the identical individual clips were recognized. No fixed 3s gate necessary on these sequences, not proof of arbitrary cold-start reliability. Friday 9/20 is a substantial unresolved anomaly; detailed per-clip rows needed before attributing to recognition vs cue/label/acquisition. All tested channels and gains and thresholds .55-.80 yield 9/20 Friday; Nabu 10/10 at .75-.90. No reason to lower threshold or boost gain based on aggregate. Mean L/R correlation .928 Friday and .921 Nabu; mix RMS157.929/117.864; no clipping even x4. All gap trials 9/20 and 10/10, reset origin differs, no proof safe state retention. Pairs legacy 6/10 and 1 other; cool 0/250 + release1/3 9/10 and 6 others; cool500/600/1000/1500 all releases 9/10 and 3 others; cool3000 7/10 and 2 others. Other hits are outside labelled window or duplicates, cannot distinguish without detailed timing; no final cooldown selected. Short 60s negatives all zero hits (Friday max .022 baseline, Nabu .094), cross-model negatives zero hits (Friday on Nabu peak .569, Nabu on Friday .284). Not a false-wake-rate certification.

Source7 AUTO, native 48000/2, buffer9600; all stages Friday unsilenced, Google source1 session9 silenced=true in foreground lab (not stock-clock coexistence). Both client and stream AEC reported. Actual rate range48008..48258, no short/zero reads. Timestamp API status success 1233 total (539+270+193+231), accepted0, rejected1233, anchored0; cause unknown until raw framePosition/nanoTime and rejection reason captured. No true hardware latency measure. getActiveMicrophones reports one SPH1642HT5H_REV_B group0 index0, processed mapping 0..11; does not establish physical capsule count or actual channel geometry. PSS stage snapshots about30-49MB. Next preserve detail TSV before profiles overwrite, examine per-clip Friday distribution, then run profiles suite. Do not select production cooldown or source from core alone. 
