# AmneziaWG licensing (WireGuard section)

HardVPN's WireGuard tab is built on the genuine AmneziaWG stack. The licenses
below were inspected in the pinned sources themselves (not assumed from the
separate Amnezia Client application, which is a different codebase with its
own licensing and is **not** used here).

| Component | Pinned source | License (as found in the source) | Distribution notes |
|---|---|---|---|
| AmneziaWG Android (`tunnel` library: `org.amnezia.awg` Java code, `libwg-go.so` JNI glue) | `amneziawg-android` submodule, tag `v3.1.20260814` (`5c16489`) | **Apache License 2.0** (`amneziawg-android/COPYING`) | Apache-2.0 obligations apply: keep the license text and copyright notices, state changes, include NOTICE content if a NOTICE file is present in what you redistribute. The tunnel sources carry their own per-file SPDX headers (`Apache-2.0`, some files also credit WireGuard LLC). |
| amneziawg-go (userspace WireGuard/AmneziaWG implementation inside `libwg-go.so`) | Go module `github.com/amnezia-vpn/amneziawg-go/v3 v3.1.20260814`, fetched by the pinned `tunnel/tools/libwg-go/go.mod` | **MIT** (`LICENSE` in amneziawg-go: "Copyright (C) 2017-2025 WireGuard LLC") | Keep the copyright and permission notice in distributions. |
| amneziawg-tools (`libwg.so`, `libwg-quick.so` in the tunnel AAR) | nested submodule `tunnel/tools/amneziawg-tools` (`ee0f0a9`) | **GPL-2.0** (`tunnel/tools/amneziawg-tools/COPYING`) | These are the upstream wg/wg-quick utilities shipped inside the tunnel AAR for the root backend. GPL-2.0 obligations apply to those binaries: the complete corresponding source is the pinned submodule itself, which is distributed with this repository; keep the GPL text available and do not add restrictions on recipients' GPL rights in those components. HardVPN code does not link them into the Xray engine; the GoBackend path used by the WireGuard tab does not require root. |
| elf-cleaner | nested submodule `tunnel/tools/elf-cleaner` (`7efc050`) | **GPL-3.0** (`tunnel/tools/elf-cleaner/COPYING`) | Build-time tool only (runs during the AAR build to strip ELF entries); it is not shipped inside the APK. Listed for completeness. |
| Transitive Go modules of amneziawg-go | `go.sum` in `tunnel/tools/libwg-go` / amneziawg-go | Per-module licenses (predominantly MIT/BSD/Apache-2.0 in the WireGuard ecosystem) | When redistributing, the assembled license set can be enumerated from the pinned `go.sum`; no additional HardVPN dependency was added beyond `androidx.annotation`/`androidx.collection` (Apache-2.0) declared for the flat AAR. |

## What HardVPN changes relative to upstream

- No AmneziaWG/AmneziaWG-Go source file is modified. Integration is a thin
  wrapper (`WireGuardEngine`) plus UI, storage (AES/GCM encryption under an
  Android Keystore key) and build wiring (submodule pin, AAR build step,
  packaging guard). Modifications to the build are documented in
  `docs/HARDVPN_BUILD.md`.
- Because GPL-2.0 components (wg tools) are present in the tunnel AAR,
  distributing the APK must keep the corresponding-source availability (the
  public repository with the pinned submodule satisfies this) and the license
  texts above must remain reachable. This file is documentation, not legal
  advice.
