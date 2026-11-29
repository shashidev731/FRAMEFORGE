# Development checkpoint

The authoritative, current FRAMEFORGE feature matrix, CI checkpoint, artifact links, legacy CI backlog audit, known limitations and next action are maintained in the repository-root CHECKPOINT.md.

Do not copy an older feature-completion table into this file. In particular:
- AI Studio currently provides transparent local heuristics only; no cloud or speech provider is connected.
- CI release APK artifacts are unsigned unless the owner configures a private release keystore.
- Physical-device playback, editing, export and recovery validation is still required.
- FRAMEFORGE must not be declared 100% complete while transitions, device validation and the other items in the root checkpoint remain open.

Last fully CI-verified baseline before the current project-duplication change: ff439e84d2a4cd870d77749ca9ea16e84d552aba, GitHub Actions run [#259](https://github.com/shashidev731/FRAMEFORGE/actions/runs/46113353878). The current change copies the source project's complete timeline into the duplicate with independent clip IDs and wraps duplicate/delete operations in Room transactions. CI #260 passed debug compilation and lint but failed one new unit test because the test expected old clip IDs; the current test-only repair compares all copied state while allowing the intentionally regenerated IDs. CI #260 failed one expected-ID assertion; CI #261 then failed to compile the repaired assertion because literal newline escapes were committed. The current commit corrects the Kotlin source; CI #262 must verify it.
