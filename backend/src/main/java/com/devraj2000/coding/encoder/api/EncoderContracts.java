package com.devraj2000.coding.encoder.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class EncoderContracts {
    private EncoderContracts() {}
    public record EncoderCapabilities(String vendor, String productVersion,
        Set<String> supportedCodeSystems, boolean codeSearch,
        boolean codeReferences, boolean codingEdits, boolean drgAnalysis) {}
    public record CodeSearchRequest(String codeSystem, String query,
        String codeSetVersion, LocalDate serviceDate) {}
    public record CodeSearchResponse(String vendor, String vendorVersion,
        List<EncoderCode> results, String correlationId) {}
    public record EncoderCode(String code, String description,
        String codeSystem, String release) {}
    public record CodeReferenceRequest(String codeSystem, String code,
        String codeSetVersion) {}
    public record CodeReferenceResponse(String code, String codeSystem,
        String release, List<Reference> references) {}
    public record Reference(String referenceId, String title, String section,
        String permittedExcerpt) {}
    public record CodingEditRequest(UUID encounterId, String codeSetVersion,
        List<String> codes) {}
    public record DrgAnalysisRequest(UUID encounterId, String grouperVersion,
        String principalDiagnosis, List<String> secondaryDiagnoses,
        List<String> procedures) {}
    public record EncoderOperationResult(String status, String vendorVersion,
        String correlationId, List<Finding> findings, String message) {}
    public record Finding(String ruleCode, String severity, String message,
        String affectedCode) {}
}
