package com.example.kontoauszuege.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankAccountDataObjectTest {

    @Test
    void isOfflineByDefault() {
        assertFalse(new BankAccountDataObject().getIsOnline());
    }

    @Test
    void storesOnlineFlag() {
        BankAccountDataObject account = new BankAccountDataObject();
        account.setIsOnline(true);

        assertTrue(account.getIsOnline());
    }

    @Test
    void missingFlagIsReadAsFalseAndSerializedAsIsOnline() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();

        BankAccountDataObject account = objectMapper.readValue(
                "{\"name\":\"Altes Konto\"}", BankAccountDataObject.class);
        assertFalse(account.getIsOnline());

        account.setIsOnline(true);
        assertTrue(objectMapper.writeValueAsString(account).contains("\"isOnline\":true"));
    }
}
