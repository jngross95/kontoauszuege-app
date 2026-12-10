package com.example.kontoauszuege.config;

import com.example.kontoauszuege.model.StatementMonthRange;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class StatementMonthRangeConverter implements Converter<String, StatementMonthRange> {

    @Override
    public StatementMonthRange convert(String source) {
        return StatementMonthRange.parse(source);
    }
}
