package com.devraj2000.coding.coding.trucode;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Maps TruCode's documented response envelope without discarding vendor details. */
public final class TruCodeDrgResultMapper {
    private TruCodeDrgResultMapper() { }

    public static List<Calculation> map(JsonNode response) {
        JsonNode rows = TruCodeDrgCalculateClient.results(response);
        List<Calculation> mapped = new ArrayList<>();
        for (JsonNode row : rows) {
            JsonNode grouping = row.path("grouping_result");
            JsonNode pricing = row.path("pricing_result");
            String drg = text(grouping, "drg");
            mapped.add(new Calculation(row.path("primary").asBoolean(false),
                    drg, text(grouping, "drg_description"), text(grouping, "mdc"),
                    text(grouping, "mdc_description"), text(grouping, "grouper_type"),
                    text(grouping, "grouper_version"), text(pricing, "pricer_type"),
                    decimal(pricing, "drg_weight"), decimal(pricing, "amlos"),
                    decimal(pricing, "gmlos"), decimal(pricing, "drg_reimbursement"),
                    pricing.path("cost_outlier").asBoolean(false),
                    TruCodeDrgCalculateClient.isGroupable(row), row));
        }
        return List.copyOf(mapped);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }
    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.decimalValue() : null;
    }

    public record Calculation(boolean primary, String drg, String description, String mdc,
            String mdcDescription, String grouperType, String grouperVersion, String pricerType,
            BigDecimal drgWeight, BigDecimal arithmeticMeanLos, BigDecimal geometricMeanLos,
            BigDecimal reimbursement, boolean costOutlier, boolean groupable, JsonNode rawResult) { }
}
