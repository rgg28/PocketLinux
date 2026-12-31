# PocketLinux

PocketLinux is based on the official GameNative source.

Target: Android ARM64, Android 15, Snapdragon 695 / Adreno 619.

Porting requirements:
- Remove third-party storefronts, account sign-in, store downloads, cloud sync,
  memberships, telemetry and social features from the application UI and code paths.
- Keep local game library, executable selection (.exe/.bat), per-game settings,
  Wine/Proton, Box64/FEX, DXVK, VKD3D-Proton, Vulkan/Turnip, audio and input.
- Do not remove runtime libraries, assets, container support or native components
  until references and launch dependencies have been checked.
