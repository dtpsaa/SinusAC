# SinusAC 1.2.1

Java combat displays the current model score immediately. A high score alone cannot add VL or trigger an instant ban. VL requires a version 2 server response with flagged=true; punishment requires the configured VL limit. Old API responses cannot authorize punishment in the new plugin.

The ML server retains its existing sustained-evidence rule for flagged. This release separates presentation from enforcement; it does not establish a new measured detection accuracy. Older plugins keep the legacy response until upgraded.

Bedrock angular distance uses spherical geometry. A ray intersecting the target bounding box is excluded from off-target-hit evidence. Other checks, including reach, remain active.

## Server update

The patch targets the deployed server revision immediately preceding 1.2.1. Back up main.py and bedrock_combat.py, then run from the ML project directory:

```sh
git apply --check /path/to/combat.patch
git apply /path/to/combat.patch
python3 -m py_compile main.py bedrock_combat.py
```

Copy test_release_121.py beside test_bedrock_changes.py and run:

```sh
python3 -m unittest -q test_release_121 test_bedrock_changes
```

Deploy the server update before upgrading the plugin. Replace the existing JAR with SinusAC-1.2.1.jar during a normal Minecraft server restart. Do not keep both plugin JARs.
