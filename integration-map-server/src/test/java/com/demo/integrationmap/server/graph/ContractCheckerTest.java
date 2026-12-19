package com.demo.integrationmap.server.graph;

import com.demo.integrationmap.model.TypeRef;
import com.demo.integrationmap.server.api.ContractFinding;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.demo.integrationmap.server.TestDescriptors.json;
import static com.demo.integrationmap.server.TestDescriptors.ref;
import static org.assertj.core.api.Assertions.assertThat;

class ContractCheckerTest {

    private static SchemaSide side(String service, String root, String... nameJsonPairs) {
        Map<String, JsonNode> schemas = new LinkedHashMap<>();
        for (int i = 0; i < nameJsonPairs.length; i += 2) {
            schemas.put(nameJsonPairs[i], json(nameJsonPairs[i + 1]));
        }
        return new SchemaSide(service, schemas, ref(root));
    }

    @Test
    void requiredFieldTheWriterLacksIsAnError() {
        SchemaSide catalog = side("catalog", "ProductModel", "ProductModel",
                "{'type':'object','properties':{'code':{'type':'string'},'creditLimitMin':{'type':'integer'},'creditLimitMax':{'type':'integer'}}}");
        SchemaSide scoring = side("scoring", "ProductLimitsDto", "ProductLimitsDto",
                "{'type':'object','required':['code','maxCreditLimit'],'properties':{'code':{'type':'string'},'creditLimitMin':{'type':'integer'},'maxCreditLimit':{'type':'integer'}}}");
        ContractChecker.Result result = ContractChecker.compare("RESPONSE", catalog, scoring, false);
        assertThat(result.status()).isEqualTo(ContractChecker.Status.MISMATCH);
        assertThat(result.findings()).singleElement().satisfies(f -> {
            assertThat(f.path()).isEqualTo("maxCreditLimit");
            assertThat(f.problem()).isEqualTo("MISSING_FIELD");
            assertThat(f.severity()).isEqualTo("ERROR");
            assertThat(f.reader().required()).isTrue();
        });
    }

    @Test
    void optionalFieldIsAWarningButNormalInRestRequests() {
        SchemaSide writer = side("scoring", "Decision", "Decision", "{'type':'object','properties':{'applicationId':{'type':'string'}}}");
        SchemaSide reader = side("notification", "Event", "Event",
                "{'type':'object','required':['applicationId'],'properties':{'applicationId':{'type':'string'},'clientPhone':{'type':'string'}}}");
        assertThat(ContractChecker.compare("PAYLOAD", writer, reader, false).findings())
                .singleElement().satisfies(f -> assertThat(f.severity()).isEqualTo("WARN"));
        assertThat(ContractChecker.compare("REQUEST", writer, reader, true).status()).isEqualTo(ContractChecker.Status.OK);
    }

    @Test
    void nestedObjectsArraysAndRefsOnEachSide() {
        SchemaSide writer = side("embossing", "Batch",
                "Batch", "{'type':'object','properties':{'cards':{'type':'array','items':{'$ref':'#/components/schemas/Card'}}}}",
                "Card", "{'type':'object','properties':{'cardId':{'type':'string'}}}");
        SchemaSide reader = side("production", "BatchDto",
                "BatchDto", "{'type':'object','properties':{'cards':{'type':'array','items':{'$ref':'#/components/schemas/CardDto'}}}}",
                "CardDto", "{'type':'object','required':['branchCode'],'properties':{'cardId':{'type':'integer'},'branchCode':{'type':'string'}}}");
        ContractChecker.Result result = ContractChecker.compare("RESPONSE", writer, reader, false);
        assertThat(result.findings()).extracting(ContractFinding::path, ContractFinding::problem, ContractFinding::severity)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("cards[].cardId", "TYPE_MISMATCH", "ERROR"),
                        org.assertj.core.groups.Tuple.tuple("cards[].branchCode", "MISSING_FIELD", "ERROR"));
    }

    @Test
    void integerIntoNumberIsFineAndExtraWriterFieldsAreIgnored() {
        SchemaSide writer = side("a", "W", "W", "{'type':'object','properties':{'amount':{'type':'integer'},'extra':{'type':'string'}}}");
        SchemaSide reader = side("b", "R", "R", "{'type':'object','properties':{'amount':{'type':'number'}}}");
        assertThat(ContractChecker.compare("PAYLOAD", writer, reader, false).status()).isEqualTo(ContractChecker.Status.OK);
    }

    @Test
    void writerEnumValuesTheReaderDoesntKnow() {
        SchemaSide writer = side("a", "W", "W", "{'type':'object','properties':{'status':{'type':'string','enum':['A','B','C']}}}");
        SchemaSide reader = side("b", "R", "R", "{'type':'object','properties':{'status':{'type':'string','enum':['A','B']}}}");
        assertThat(ContractChecker.compare("PAYLOAD", writer, reader, false).findings()).singleElement().satisfies(f -> {
            assertThat(f.problem()).isEqualTo("UNKNOWN_ENUM_VALUES");
            assertThat(f.severity()).isEqualTo("WARN");
            assertThat(f.message()).contains("[C]");
        });
    }

    @Test
    void unknownSidesAndCyclesAreSafe() {
        SchemaSide unknown = new SchemaSide("a", Map.of(), new TypeRef("java.lang.String", null, null, true));
        SchemaSide reader = side("b", "R", "R", "{'type':'object','properties':{'x':{'type':'string'}}}");
        assertThat(ContractChecker.compare("PAYLOAD", unknown, reader, false).status()).isEqualTo(ContractChecker.Status.UNKNOWN);

        SchemaSide cyclicWriter = side("a", "Node", "Node",
                "{'type':'object','properties':{'name':{'type':'string'},'child':{'$ref':'#/components/schemas/Node'}}}");
        SchemaSide cyclicReader = side("b", "Node", "Node",
                "{'type':'object','properties':{'name':{'type':'string'},'child':{'$ref':'#/components/schemas/Node'}}}");
        assertThat(ContractChecker.compare("PAYLOAD", cyclicWriter, cyclicReader, false).status()).isEqualTo(ContractChecker.Status.OK);

        SchemaSide map = side("a", "M", "M", "{'type':'object','additionalProperties':{'type':'string'}}");
        assertThat(ContractChecker.compare("PAYLOAD", map, reader, false).status()).isEqualTo(ContractChecker.Status.OK);
    }
}
