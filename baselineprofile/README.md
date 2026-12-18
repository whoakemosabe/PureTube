# Startup profile

Puretube is installed from GitHub, not the Play Store, so Android gets no start-up profile from
Google Play. The app ships its own in `app/src/main/baseline-prof.txt`. This module records a
fresh one on an emulator:

1. On GitHub, open Actions > Startup profile > Run workflow.
2. When it finishes, download the `startup-profile` artifact.
3. Replace `app/src/main/baseline-prof.txt` with the file in it and commit.

Locally (needs an emulator-capable machine):
`./gradlew :baselineprofile:pixel6Api34BenchmarkAndroidTest -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect`

The same run times cold start and Home scrolling on the emulator (`ScrollBenchmark`), with and
without the profile, and lists the numbers on the run's summary page.
