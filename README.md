# Medical Coding Portal

Single-application Vaadin + Spring Boot medical coding platform.

## Malware scanning

Uploaded documents are encrypted at rest and remain quarantined until the background ClamAV worker receives an explicit clean verdict. See docs/security/malware-scan-workflow.md for local setup, state transitions, and operational controls.
