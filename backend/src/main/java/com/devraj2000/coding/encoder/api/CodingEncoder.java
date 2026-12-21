package com.devraj2000.coding.encoder.api;

import static com.devraj2000.coding.encoder.api.EncoderContracts.*;

import java.util.Optional;

/** Vendor-neutral boundary; implement only contract-confirmed capabilities. */
public interface CodingEncoder {
    EncoderCapabilities capabilities();
    CodeSearchResponse searchCodes(CodeSearchRequest request);
    Optional<CodeReferenceResponse> getCodeReference(CodeReferenceRequest request);
    EncoderOperationResult runEdits(CodingEditRequest request);
    EncoderOperationResult analyseDrg(DrgAnalysisRequest request);
}
