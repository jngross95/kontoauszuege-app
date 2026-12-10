package com.example.kontoauszuege.controller;

import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.StatementMonthRange;
import com.example.kontoauszuege.service.BankStatementService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bank-statements")
public class BankStatementApi {

    private final BankStatementService bankStatementService;

    public BankStatementApi(BankStatementService bankStatementService) {
        this.bankStatementService = bankStatementService;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<BankStatementDataObject> getStatements(
            @RequestParam(name = "filter", required = false) String filter,
            @RequestParam(name = "iban", required = false) String iban,
            @RequestParam(name = "bookingDateRange", required = false) StatementMonthRange bookingDateRange) {
        return bankStatementService.getStatements(filter, iban, bookingDateRange);
    }
}
