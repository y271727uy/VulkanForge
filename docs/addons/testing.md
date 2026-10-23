# Verifying an addon

Run the repository build with:

```powershell
.\gradlew.bat build --no-daemon --no-problems-report
```

The minimized source distribution does not retain the former in-repository
contract-test sources or their standalone Gradle tasks. Runtime API behavior
must be verified with an external Forge client and addon fixture.

Compile the source examples with:

```powershell
.\gradlew.bat compileAddonExamples --no-daemon --no-problems-report
```
