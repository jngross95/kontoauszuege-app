package com.example.kontoauszuege.model;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.example.kontoauszuege.service.DataAccess.DataObject;

@JsonPropertyOrder({
        "name",
        "bic",
        "user",
        "bankPin"
})
public class BankContactDataObject extends DataObject {

    private String name;
    private String bic;
    private String user;
    private String bankPin;

    public String getName() {
        return name;
    }
    public void  setName(String str) {
        this.name = str;
    }

    public String getBic() {
        return bic;
    }

    public void setBic(String bic) {
        this.bic = bic;
    }

    public String getUser() {
        return user;
    }

    public void setUser(String user) {
        this.user = user;
    }

    public String getBankPin() {
        return bankPin;
    }

    public void setBankPin(String bankPin) {
        this.bankPin = bankPin;
    }
}
