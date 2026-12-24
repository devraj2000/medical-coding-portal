package com.devraj2000.coding.encoder.trucode;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

/** On-demand smoke verification using a vendor-approved non-PHI test code. */
@Service
public class TruCodeConnectivityVerifier {
    private final TruCodeCodeService codeService;

    public TruCodeConnectivityVerifier(TruCodeCodeService codeService) {
        this.codeService = codeService;
    }

    public VerificationResult verify(String sampleCode, String sampleCodeType, LocalDate serviceDate) {
        if (!codeService.isEnabled()) {
            return new VerificationResult(false, false, false, "TruCode integration is disabled.");
        }
        List<Map<String, Object>> metadata = codeService.getMetadata();
        if (metadata == null || metadata.isEmpty()) {
            return new VerificationResult(false, true, false, "Metadata endpoint returned no code types.");
        }
        Map<String, Object> description = codeService.getDescription(sampleCode, sampleCodeType, serviceDate);
        boolean matches = sampleCode.equals(String.valueOf(description.get("value")))
                && sampleCodeType.equals(String.valueOf(description.get("code_type")));
        return new VerificationResult(matches, true, true,
                matches ? "Metadata and description checks passed."
                        : "Description endpoint responded, but returned code identity did not match the request.");
    }

    public record VerificationResult(boolean successful, boolean metadataReachable,
            boolean descriptionReachable, String message) { }
}
