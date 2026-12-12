package com.example.kontoauszuege.view;

import com.example.kontoauszuege.service.Backup;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

class RestoreDialog extends Dialog {

    private final Button okButton;

    RestoreDialog(Backup backup) {
        setHeaderTitle("Restaurieren");

        Map<Backup.RestoreCategory, Checkbox> checkboxes = new LinkedHashMap<>();
        VerticalLayout selection = new VerticalLayout();
        selection.setPadding(false);
        selection.setSpacing(false);

        for (Backup.RestoreCategory category : Backup.RestoreCategory.values()) {
            Checkbox checkbox = new Checkbox(category.getLabel());
            checkboxes.put(category, checkbox);
            selection.add(checkbox);
        }

        Button cancelButton = new Button("Abbrechen", e -> close());
        okButton = new Button("OK", e -> {
            Set<Backup.RestoreCategory> auswahl = EnumSet.noneOf(Backup.RestoreCategory.class);
            checkboxes.forEach((category, checkbox) -> {
                if (checkbox.getValue()) {
                    auswahl.add(category);
                }
            });
            backup.restaurieren(auswahl);
            close();
        });
        okButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        add(selection);
        getFooter().add(cancelButton, okButton);
    }

    Button getOkButton() {
        return okButton;
    }
}
