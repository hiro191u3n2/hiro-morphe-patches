# Berry Browser link navigation in Hiro v1.0.479

This update changes two Berry Browser selections. It keeps the installed app resolver, user rules, confirmation prompts, and startup behavior. It adds no prefetch or cached routing decisions.

- The foreground-tab patch applies the new instruction changes only to 3.84.37. After the URL action, rewrite and tab rules finish, HTTP and HTTPS links can reach the existing WebView return directly. The subscription host retains the original handler. Custom schemes still undergo delimiter, URI type and scheme checks. The external app filter now tests the same HTTP schemes directly in the original candidate order.
- The Instagram extension initializes path and token matchers on demand. It consumes pending share state before rejecting unrelated main-frame links. For an already selected Instagram 456.0.0.53.78 handler, the explicit resolution provides the activity information. Check the exact package, activity, export, permission and application state before changing the intent. Preserve the selected handler on failure.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the tools listed below.

    bash build.sh Hiro_Morphe_Patches_v1.0.478.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.479.mpp 2026-12-12T19:28:06

Expected SHA-256 is `c698f38517e1ade72b6291179ea15d6ce272c45e40967203949244d3bfa223ed`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Verification

- Rebuilt Berry 3.84.37 with all six selections and with MessageQueue off. Verified the expected target SDK 37 and 36 and rebuilt 3.84.27. Compared manifests, unrelated files and profile metadata with 1.0.478.
- Compared extracted DEX branches with 1.0.478 using simulated URI and intent filter responses across 9,016 routing cases, 150,200 scheme checks and 2,194 candidate checks. Normal HTTPS and sample intent and custom links avoided eight temporary string concatenations in the scheme tests.
- Ran API 37 tests for ordinary browsing, shared links, redirects, handoff, startup and tab restoration. The comparison covered 11,520 combinations of URLs, request flags and pending share state. No device latency measurement is claimed.
