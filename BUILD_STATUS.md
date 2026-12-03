# OpenMend build status

- Source project: complete and packaged.
- Target: Minecraft 1.21.11, Fabric Loader 0.20.1, Java 21.
- Standalone calculation test: `MendMathSelfTest` — 4 scenarios passed.
- Resource JSON validation: passed.
- Privacy source scan: no HTTP client, HWID, MachineGuid, MAC-address enumeration, or process execution references found in the Java/resources.
- Gradle/Loom build: not run. This environment has no Gradle executable or cached Minecraft/Fabric artifacts, and cannot resolve the required Maven hosts. Therefore no installable `.jar` is claimed or included.

To build in an environment with JDK 21, Gradle 9.8.2, and Maven access:

```bash
gradle build
```

Expected output:

```text
build/libs/openmend-1.0.0.jar
```

A successful Gradle build is not a substitute for in-game validation. Test the controller, inventory clicks, GUI, Mod Menu entrypoint, HUD, and XP timing on Minecraft 1.21.11 before relying on it.
