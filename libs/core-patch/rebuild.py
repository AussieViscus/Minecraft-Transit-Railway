"""Rebuild the vendored simulation core from its original jar and core.patch.

Run python3 libs/core-patch/rebuild.py with Git and JDK 8 javac on PATH.
An optional argument selects the javac executable. Zulu 8u452 was used to
verify that the unpatched sources produce byte-identical original classes.
The rebuild downloads pinned upstream inputs and leaves other jar entries intact.
"""

import hashlib
import os
from copy import copy
from pathlib import Path
from shutil import copyfile
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from zipfile import ZipFile


PATCH_DIR = Path(__file__).resolve().parent
LIBS = PATCH_DIR.parent
JAR_NAME = "Transport-Simulation-Core-0.0.1.jar"
PACKAGE = Path("org/mtr/core")
SOURCE_DIR = Path("src/main/java") / PACKAGE
ORIGINAL_CLASSES = (
    "data/Depot", "data/PathData", "data/Rail", "data/Route", "data/RoutePlatformData", "data/Siding", "data/Vehicle",
    "data/VehicleCar", "data/VehicleExtraData", "data/VehicleRidingEntity", "operation/ArrivalResponse", "operation/ListDataResponse", "operation/UpdateDataRequest",
    "path/SidingPathFinder",
)
NEW_CLASSES = ("data/ApproachSpeeds", "data/RailSpeedLimit", "data/SignalBlocks", "data/TrainPerformance", "data/TrainHorns", "path/RouteMarkerPathFinder")
UPSTREAM = "https://raw.githubusercontent.com/Minecraft-Transit-Railway"
CORE_REV = "ecde7247f4200a417ff19dd257276f40e666d11b"
MOD_REV = "92da2bc58bea88b1afff5bcffbd42c991dc937e5"
MAVEN = "https://repo.maven.apache.org/maven2"


def download(url, destination, digest=None):
    with urlopen(url, timeout=60) as response:
        data = response.read()
    if digest and hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(f"Unexpected SHA-256 for {url}")
    destination.write_bytes(data)


def compile_classes(work, names, classpath, javac, output):
    # Match the Java 8 APIs and relocated libraries used in the mod's core jar.
    compile_dir = work / "javac-src"
    compile_dir.mkdir(exist_ok=True)
    sources = []
    for name in names:
        source = (work / SOURCE_DIR / (name + ".java")).read_text(encoding="utf-8")
        source = source.replace("import it.unimi.dsi.fastutil.", "import org.mtr.libraries.it.unimi.dsi.fastutil.")
        source = source.replace("import com.google.gson.", "import org.mtr.libraries.com.google.gson.")
        source = source.replace("Math.clamp(", "Utilities.clamp(")
        source = source.replace(".removeFirst()", ".remove(0)").replace(".getFirst()", ".get(0)")
        source = source.replace("routePlatformInfoList.removeLast()", "routePlatformInfoList.remove(routePlatformInfoList.size() - 1)")
        file = compile_dir / (name + ".java")
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(source, encoding="utf-8")
        sources.append(file)
    output.mkdir()
    subprocess.run([javac, "-encoding", "UTF-8", "-g", "-cp", classpath, "-d", output, *sources], check=True)
    return output


def rebuild(work, staging, javac):
    original = work / JAR_NAME
    download(f"{UPSTREAM}/Minecraft-Transit-Railway/{MOD_REV}/libs/{JAR_NAME}", original,
             "9c4b6d31072232d4d9849d0b1f0634f920b30efef631781c715f6f055d6747f4")
    dependencies = [original, LIBS / "Shadow-Libraries-util-0.0.1.jar"]
    for artifact, digest in (
        ("com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.jar", "766ad2a0783f2687962c8ad74ceecc38a28b9f72a2d085ee438b7813e928d0c7"),
        ("org/apache/logging/log4j/log4j-api/2.19.0/log4j-api-2.19.0.jar", "5ccb24ad9f92e768d0bc456d3061a737951262df803e004d2cad096b75a88d60"),
    ):
        dependency = work / Path(artifact).name
        download(f"{MAVEN}/{artifact}", dependency, digest)
        dependencies.append(dependency)
    classpath = os.pathsep.join(map(str, dependencies))

    for name in ORIGINAL_CLASSES:
        path = SOURCE_DIR / (name + ".java")
        (work / path).parent.mkdir(parents=True, exist_ok=True)
        download(f"{UPSTREAM}/Transport-Simulation-Core/{CORE_REV}/{path.as_posix()}", work / path)

    with ZipFile(original) as base:
        output = compile_classes(work, ORIGINAL_CLASSES, classpath, javac, work / "original-classes")
        for file in output.rglob("*.class"):
            if base.read(file.relative_to(output).as_posix()) != file.read_bytes():
                raise ValueError(f"Original {file.name} was not reproduced. Use JDK 8 javac.")

        subprocess.run(["git", "apply", PATCH_DIR / "core.patch"], cwd=work, check=True,
                       env={**os.environ, "GIT_CEILING_DIRECTORIES": str(work.parent)})
        # Shared by the lineside display and the simulation's read-only signal lookahead.
        copyfile(PATCH_DIR / "SignalBlocks.java", work / SOURCE_DIR / "data/SignalBlocks.java")
        copyfile(PATCH_DIR / "TrainPerformance.java", work / SOURCE_DIR / "data/TrainPerformance.java")
        copyfile(PATCH_DIR / "TrainHorns.java", work / SOURCE_DIR / "data/TrainHorns.java")
        output = compile_classes(work, ORIGINAL_CLASSES + NEW_CLASSES, classpath, javac, work / "patched-classes")
        classes = {file.relative_to(output).as_posix(): file for file in output.rglob("*.class")}
        candidate = staging / JAR_NAME
        with ZipFile(candidate, "w") as target:
            for entry in base.infolist():
                replacement = classes.pop(entry.filename, None)
                data = replacement.read_bytes() if replacement else base.read(entry)
                target.writestr(copy(entry), data)
            for name, file in sorted(classes.items()):
                added = copy(base.getinfo((PACKAGE / "data/Vehicle.class").as_posix()))
                added.filename = name
                target.writestr(added, file.read_bytes())

    # Keep the original until the complete candidate has been written.
    os.replace(candidate, LIBS / JAR_NAME)


if __name__ == "__main__":
    with TemporaryDirectory() as temporary, TemporaryDirectory(dir=LIBS) as staging:
        rebuild(Path(temporary), Path(staging), sys.argv[1] if len(sys.argv) > 1 else "javac")
