# RakshaChetna development rules

- Verify that the current Git branch is `android` before making changes and again before any authorized commit or push. Keep all work on that branch. Never switch to, modify, merge, or delete another branch.
- Get explicit user approval before committing or pushing. Preserve user changes and the Git ignore rules for secrets and generated artifacts.
- Maintain a single `:app` Gradle module and minimum SDK 26 unless the project owner changes those constraints. Use idiomatic Kotlin, Compose Material 3, Navigation Compose, ViewModels, coroutines, and StateFlow. Keep UI, device access, domain rules, and persistence in their respective packages.
- Keep dependencies pinned in the version catalog. Add or upgrade them only when required by the task. Keep credentials, signing files, and environment-specific settings out of the repository.
- Represent unavailable data and failed actions explicitly. Never generate dummy sensor readings, assign risk from missing inputs, or claim that an emergency alert was delivered without evidence. Keep real-world safety capabilities disabled until validated.
- Minimize collection and retention of personal data. Review permissions, backup and device transfer, and data handling when introducing sensitive features.
- Run `gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest` for changes to the Android foundation. Fix blocking errors and record any checks that could not run.
- Update `DEVELOPMENT_CHECKLIST.md` when work is completed. Keep the README aligned with the functionality that can be demonstrated.
