# 0007. Platform targets

Status: accepted

| Platform | Minimum | Notes |
| --- | --- | --- |
| Android | API 26 | Compose, Material 3, dynamic color on 12+ |
| iOS, iPadOS | 17 | System Liquid Glass applies on 26 through availability checks |
| macOS | 14 | Apple silicon only: Kotlin/Native deprecates the Intel target |

## Consequences

- Intel Macs are not supported by the native rebuild. The Flutter app keeps shipping for them until that is decided.
- The JVM target exists for fast tests and tools, not as a product.
