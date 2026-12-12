package com.example.kontoauszuege.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankStatementDataObjectTest {

    @Test
    void readsLegacyEmpfaenger2AndWritesEmpfaengerUltm() {
        ObjectMapper objectMapper = new ObjectMapper();

        BankStatementDataObject statement = objectMapper.readValue(
                "{\"empfaenger\":\"Empfänger\",\"empfaenger2\":\"Endempfänger\"}",
                BankStatementDataObject.class);

        assertEquals("Endempfänger", statement.getEmpfaengerUltm());
        assertEquals("Endempfänger", statement.getEmpfaengerUI());

        String json = objectMapper.writeValueAsString(statement);
        assertTrue(json.contains("\"empfaengerUltm\":\"Endempfänger\""), json);
        assertFalse(json.contains("\"empfaenger2\""), json);
    }

    @Test
    void empfaengerUiIsComputedButNotSerialized() {
        BankStatementDataObject statement = new BankStatementDataObject();
        statement.setEmpfaenger("Empfänger");

        assertEquals("Empfänger", statement.getEmpfaengerUI());

        String json = new ObjectMapper().writeValueAsString(statement);
        assertFalse(json.contains("\"empfaengerUI\""), json);
    }
}
