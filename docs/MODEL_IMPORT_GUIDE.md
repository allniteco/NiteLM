# Importing the reference model

Download on the development machine and verify the immutable artifact before copying it to your device.

```powershell
$dir = Join-Path $env:LOCALAPPDATA 'NiteLM/models'
New-Item -ItemType Directory -Force $dir | Out-Null
$model = Join-Path $dir 'Qwen3.5-0.8B-Q4_K_M.gguf'
curl.exe --fail --location --retry 2 -o "$model.part" https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0/Qwen3.5-0.8B-Q4_K_M.gguf
if ($LASTEXITCODE -ne 0) { throw 'Download failed' }
if ((Get-Item "$model.part").Length -ne 532517120 -or
    (Get-FileHash "$model.part").Hash -ne 'bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517') {
    throw 'Model verification failed'
}
Move-Item "$model.part" $model
```

Transfer the file to Downloads using USB file transfer or ADB on a development device.

```powershell
$adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
& $adb push $model /sdcard/Download/Qwen3.5-0.8B-Q4_K_M.gguf
```

In NiteLM, open **Model Store → Import model** and tap **Choose file**. Select the GGUF from Downloads, review its name and size, then tap **Import model**. After validation, open **Installed models**, tap **Activate** and return to chat. Use **Unload** to release the runtime and **Remove** to delete the private model copy. Conversation history remains available.

If the picker cannot open a cloud-backed document while offline, copy the file to Downloads first. If loading is rejected because of available memory or thermal status, release other workloads or wait for the device to cool. If a prompt exceeds the context limit, shorten it or reduce the output allowance.

If Android's Downloads shortcut does not list an ADB-copied file, open the device's internal storage root in the picker and browse to the actual folder. The OnePlus device was verified using a dedicated folder under internal storage.
