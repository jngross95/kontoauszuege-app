package com.example.kontoauszuege.view;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.service.BankAccountService;
import com.example.kontoauszuege.service.BankStatementService;
import com.example.kontoauszuege.service.BaseService;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;

class BankkontenViewTest {

    @Test
    void newAccountShowsOnlineCheckboxUncheckedByDefault() {
        BankAccountService bankAccountService = new BankAccountService(null) {
            @Override
            public List<BankAccountDataObject> getAllBankAccounts() {
                return List.of();
            }
        };
        BankStatementService bankStatementService = new BankStatementService(null, null, null);
        BankkontenView view = new BankkontenView(
                bankAccountService, bankStatementService, new BaseService(null));

        UI.setCurrent(new UI());
        try {
            findComponent(view, Button.class, "Neu").click();

            assertFalse(findComponent(view, Checkbox.class, "Online").getValue());
        } finally {
            UI.setCurrent(null);
        }
    }

    private static <T extends Component> T findComponent(
            Component root, Class<T> componentType, String label) {
        if (componentType.isInstance(root)) {
            T component = componentType.cast(root);
            String text = component instanceof Button button ? button.getText()
                    : component instanceof Checkbox checkbox ? checkbox.getLabel()
                    : null;
            if (label.equals(text)) {
                return component;
            }
        }

        return root.getChildren()
                .map(child -> findComponent(child, componentType, label))
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(null);
    }
}
