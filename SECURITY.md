# Security policy

Shelly handles SSH credentials, so security reports are a priority.

## Supported versions

Only the [latest release](https://github.com/nullstacks/shelly/releases/latest) receives security fixes.

## Reporting a vulnerability

**Do not open a public issue.** Use [private vulnerability reporting](https://github.com/nullstacks/shelly/security/advisories/new) and include:

- the Shelly and Android versions;
- what an attacker could do;
- steps to reproduce it, using a test server and test credentials.

Do not include real passwords, private keys or server addresses.

Shelly is maintained by one person, so response times vary. You will be told whether the report is confirmed and when a fix is released, and credited if you wish. Please allow time for a fix before sharing details publicly.

## Scope

Useful reports include exposed credentials or keys, host verification bypasses, app lock bypasses, unintended command execution, and backup encryption flaws. Report problems in third-party components to their own projects too.

## Official builds

Download Shelly only from [GitHub Releases](https://github.com/nullstacks/shelly/releases). Since 0.25.0, the signing certificate's SHA-256 fingerprint is:

```
4f5f3981dc8d8a740fd0c5b7d05a46b2b2abcbca13e746ecaa3d886375175aa9
```
