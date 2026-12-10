package com.example.kontoauszuege.controller;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.service.BankAccountService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bank-accounts")
public class BankAccountApi {

    private final BankAccountService bankAccountService;

    public BankAccountApi(BankAccountService bankAccountService) {
        this.bankAccountService = bankAccountService;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<BankAccountDataObject> getAllBankAccounts() {
        return bankAccountService.getAllBankAccounts();
    }
}
