# Native bridge integration — MVP

The complete research log, confirmed physical tests, Binder/protobuf reference, stability incident and implementation plan are maintained in [Native Bridge Research](https://github.com/tommaso82/helios-ai/blob/native-bridge-probe/docs/NATIVE-BRIDGE-RESEARCH.md).

Start from this Gemini Live branch, keep the original Google launcher and firmware. Reuse the working voice pipeline; extract a local native bridge from the research branch. Gemini Live function calling, service lifecycle/background wake, callback safety and verified tool results are the remaining integration tasks. The experimental callback has an unresolved possible relationship with MediaShell UI crashes; do not ship permanent native control until this is addressed. Volume read/write can be isolated from that callback. Do not promise timer creation, media launch, brightness writes or other unverified features in the initial build. No new application changes made by this documentation.
