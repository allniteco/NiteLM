# Builds sherpa-onnx 2.0.3 with pocket-stream.patch (Pocket TTS audio decoded while it is generated) and repacks the
# official 2.0.3 AAR with the rebuilt JNI library. Debug/Live experiments only; see docs/LIVE_LEDGER.md.
# Reproducible: the work folder's path is mapped out of the binary (-ffile-prefix-map), so two builds in different
# folders give the same library. Inputs are pinned: the sherpa-onnx tag commit, the ONNX Runtime zip (whose libraries
# must be byte-identical to the AAR's, checked per ABI), the official AAR (checked by app/build.gradle.kts). Usage:
#   .\tools\sherpa-onnx\build-patched.ps1 -Work C:\path\to\scratch [-Abis arm64-v8a,x86_64] [-Jobs N]
# (x86_64 is for 16 KB-page emulator tests.) Then build the app with -PnitelmSherpaAar=<printed aar>
# -PnitelmSherpaSha256=<printed sha>.
param([Parameter(Mandatory)][string]$Work, [string[]]$Abis = @("arm64-v8a"), [int]$Jobs = 8)
$ErrorActionPreference = "Stop"
$here = $PSScriptRoot
$ndk = "$env:LOCALAPPDATA\Android\Sdk\ndk\29.0.14206865"
$cmakeBin = "$env:LOCALAPPDATA\NiteLM\build-tools\cmake\data\bin"
$tc = "$ndk\toolchains\llvm\prebuilt\windows-x86_64\bin"
$aar = "$env:USERPROFILE\.gradle\caches\nitelm\sherpa-onnx-2.0.3.aar"
$commit = "38016c6e0622e90bf417c35e8b47e0eb805af417" # tag v2.0.3
$ortSha = "01518867F78241138B6AA25925802E843A4FA9085AF8D303D49E35BBB52AFF4D"
function Slash([string]$p) { $p.Replace('\', '/') }
New-Item -ItemType Directory -Force $Work | Out-Null

$src = "$Work\sherpa-onnx"
if (-not (Test-Path $src)) { git clone -q --depth 1 --branch v2.0.3 https://github.com/k2-fsa/sherpa-onnx.git $src }
if ((git -C $src rev-parse HEAD) -ne $commit) { throw "sherpa-onnx is not at v2.0.3 ($commit)" }
git -C $src checkout -q -- .
git -C $src apply --ignore-whitespace "$here\pocket-stream.patch"

$ort = "$Work\ort"
if (-not (Test-Path "$ort\headers")) {
    New-Item -ItemType Directory -Force $ort | Out-Null
    curl.exe -sSL --fail -o "$ort\ort.zip" https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.28.2/onnxruntime-android-1.28.2.zip
    if ((Get-FileHash "$ort\ort.zip").Hash -ne $ortSha) { throw "ONNX Runtime zip does not match its pin" }
    tar -xf "$ort\ort.zip" -C $ort
}
$env:SHERPA_ONNXRUNTIME_INCLUDE_DIR = Slash "$ort\headers"
$env:PATH = "$cmakeBin;$env:PATH"
$prefix = "-ffile-prefix-map=$(Slash $Work)=/w"
$swaps = @()
foreach ($abi in $Abis) {
    # The runtime this library links against must be the one the AAR ships.
    $stockOrt = python -I -c "import hashlib,sys,zipfile; print(hashlib.sha256(zipfile.ZipFile(sys.argv[1]).read(sys.argv[2])).hexdigest())" $aar "jni/$abi/libonnxruntime.so"
    if ((Get-FileHash "$ort\jni\$abi\libonnxruntime.so").Hash -ne $stockOrt.ToUpper()) { throw "ONNX Runtime $abi differs from the AAR's" }
    $env:SHERPA_ONNXRUNTIME_LIB_DIR = Slash "$ort\jni\$abi"
    $build = "$src\build-android-$abi"
    # The same options as upstream build-android-arm64-v8a.sh (shared ONNX Runtime, JNI, TTS and diarization on).
    cmake -S $src -B $build -G Ninja "-DCMAKE_MAKE_PROGRAM=$cmakeBin\ninja.exe" "-DCMAKE_TOOLCHAIN_FILE=$(Slash $ndk)/build/cmake/android.toolchain.cmake" `
        -DSHERPA_ONNX_ENABLE_TTS=ON -DSHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=ON -DSHERPA_ONNX_ENABLE_BINARY=OFF -DCMAKE_BUILD_TYPE=Release `
        "-DCMAKE_C_FLAGS=$prefix" "-DCMAKE_CXX_FLAGS=$prefix" `
        "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-s" <# local symbols carry path-hashed .llvm.<n> names; dropping them at link keeps the build ID reproducible #> `
        -DBUILD_SHARED_LIBS=ON -DSHERPA_ONNX_ENABLE_PYTHON=OFF -DSHERPA_ONNX_ENABLE_TESTS=OFF -DSHERPA_ONNX_ENABLE_CHECK=OFF `
        -DSHERPA_ONNX_ENABLE_PORTAUDIO=OFF -DSHERPA_ONNX_ENABLE_JNI=ON -DSHERPA_ONNX_LINK_LIBSTDCPP_STATICALLY=OFF -DSHERPA_ONNX_ENABLE_C_API=OFF `
        -DSHERPA_ONNX_ENABLE_RKNN=OFF -DSHERPA_ONNX_ENABLE_QNN=OFF "-DANDROID_ABI=$abi" -DANDROID_PLATFORM=android-21 | Select-Object -Last 1
    cmake --build $build --target sherpa-onnx-jni -j $Jobs
    if ($LASTEXITCODE -ne 0) { throw "build failed ($abi)" }
    $lib = "$Work\libsherpa-onnx-jni-$abi.so"
    & "$tc\llvm-strip.exe" --strip-unneeded -o $lib "$build\lib\libsherpa-onnx-jni.so"
    # Android 15+ 16 KB pages: every LOAD segment must be 16 KB aligned.
    $align = & "$tc\llvm-readelf.exe" -lW $lib | Select-String "LOAD" | ForEach-Object { ($_.Line -split '\s+')[-1] } | Sort-Object -Unique
    if ($align -ne "0x4000") { throw "LOAD alignment is $align, not 16 KB ($abi)" }
    "library $abi sha256 $((Get-FileHash $lib).Hash)"
    $swaps += "jni/$abi/libsherpa-onnx-jni.so=$lib"
}
$out = "$Work\sherpa-onnx-2.0.3-nitelm-pocketstream.aar"
$sha = python -I "$here\repack_aar.py" $aar $out @swaps
"aar $out"
"aar sha256 $sha"
