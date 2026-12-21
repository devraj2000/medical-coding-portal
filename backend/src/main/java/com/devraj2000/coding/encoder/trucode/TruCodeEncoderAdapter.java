package com.devraj2000.coding.encoder.trucode;

import com.devraj2000.coding.encoder.api.CodingEncoder;
import com.devraj2000.coding.encoder.api.EncoderContracts.*;
import java.util.Optional;
import java.util.Set;

/**
 * Safe placeholder until vendor-approved API/SDK contract is configured.
 * No undocumented endpoint or response format is assumed.
 */
public final class TruCodeEncoderAdapter implements CodingEncoder {
    private UnsupportedOperationException notConfigured() {
        return new UnsupportedOperationException("TruCode API/SDK contract not configured");
    }
    @Override public EncoderCapabilities capabilities() {
        return new EncoderCapabilities("TruCode", "UNCONFIGURED", Set.of(),
            false, false, false, false);
    }
    @Override public CodeSearchResponse searchCodes(CodeSearchRequest request) {
        throw notConfigured();
    }
    @Override public Optional<CodeReferenceResponse> getCodeReference(CodeReferenceRequest request) {
        throw notConfigured();
    }
    @Override public EncoderOperationResult runEdits(CodingEditRequest request) {
        throw notConfigured();
    }
    @Override public EncoderOperationResult analyseDrg(DrgAnalysisRequest request) {
        throw notConfigured();
    }
}
