package com.autox.mcp.salesforce;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SalesforceRouteBuilderTest {

    private final SalesforceRouteBuilder.Registry registry = new SalesforceRouteBuilder.Registry();

    @Test
    void validatesKnownAndCustomFieldNames() {
        assertThat(registry.isValidField("lead", "Email")).isTrue();
        assertThat(registry.isValidField("lead", "Customer_Tier__c")).isTrue();
        assertThat(registry.isValidField("lead", "Email FROM Lead")).isFalse();
        assertThat(registry.isValidField("lead", "Account.Owner.Name")).isFalse();
    }

    @Test
    void filtersPayloadToWritableSafeFields() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("Email", "person@example.com");
        payload.put("Customer_Tier__c", "gold");
        payload.put("Bad Field", "drop");
        payload.put("Phone", " ");
        payload.put("Name", null);

        Map<String, Object> filtered = registry.filterPayload("lead", payload);

        assertThat(filtered)
                .containsEntry("Email", "person@example.com")
                .containsEntry("Customer_Tier__c", "gold")
                .doesNotContainKeys("Bad Field", "Phone", "Name");
    }

    @Test
    void escapesSoqlLiteralValues() {
        assertThat(registry.escapeSoqlValue("O'Hara\\North\nTab\t"))
                .isEqualTo("O\\'Hara\\\\North\\nTab\\t");
    }
}
