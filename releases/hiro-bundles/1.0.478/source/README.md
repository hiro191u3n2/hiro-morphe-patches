# Berry Browser link navigation in Hiro v1.0.478

This update to the foreground-tab patch targets Berry Browser 3.84.37. It reduces work when following links in the same tab and when processing the resulting subresource requests. The original WebView startup timer, extension code, navigation decisions and network behavior are unchanged.

- Four URL matching sites use Berry's existing empty sequence when the live rule list is empty. The list is read again on each pass, so edits take effect without invalidating a separate cache.
- Read the last valid Accept value in iteration order. Keep the original validators, trimming and exception handler for candidate values. Avoid the temporary copy of all headers. Skip the split sequence for absent, wildcard and single-value inputs, and retain Berry's own multi-value handling and URL fallback.
- Avoid extracting a host only if both domain lists refer to Berry's canonical empty list. Resume at the original URL cache and rule checks. Neither the HTTP request nor its headers are modified.

## Build

Use JDK 21, Bash, GNU coreutils, unzip, Python 3 and the tools listed below.

    bash build.sh Hiro_Morphe_Patches_v1.0.477.mpp "$TOOLS" Hiro_Morphe_Patches_v1.0.478.mpp 2026-12-12T19:08:16

Expected SHA-256 is `224a92cb7d2fcd7021d5a18f4177fe662a96a934c85a2809df7906ab756f06bc`.

| File in the tools directory | SHA-256 |
| --- | --- |
| provider.jar (Morphe Desktop 2.3.0-dev.3) | `2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce` |
| r8.jar (D8 8.13.17) | `d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74` |
| java-base.jar | `028c429a6435d5ac3e669d66fcb40097aae938c221a26bfffedf26c651efb7a8` |
| android.jar | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |

## Verification

- Rebuilt the split Berry 3.84.37 package with all six patches and with the queue patch turned off. Checked target SDK 37 and 36 respectively. Also rebuilt 3.84.27.
- Compared extracted code for header selection, MIME classification and domain policy against v1.0.477. Tests included mixed-case and duplicate names, malformed values, wildcards, quality parameters, populated lists and rule updates. Checks use synthetic inputs and simulated collaborators.
- Verified the four empty-list branches and retained instruction targets in the original navigation routines. Rechecked startup on simulated API 37, tab restoration and ordinary navigation. No on-device page load time is claimed.
