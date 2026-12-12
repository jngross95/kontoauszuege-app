package com.example.kontoauszuege.view;

import com.example.kontoauszuege.service.Backup;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RestoreDialogTest {

    @Test
    void restaurierenUsesSelectedCategories() {
        AtomicReference<Set<Backup.RestoreCategory>> restoredSelection = new AtomicReference<>();
        Backup backup = new Backup(null, null, null, null, null, null, new ObjectMapper()) {
            @Override
            public void restaurieren(Set<RestoreCategory> auswahl) {
                restoredSelection.set(auswahl);
            }
        };

        UI ui = new UI();
        UI.setCurrent(ui);
        try {
            RestoreDialog dialog = new RestoreDialog(backup);
            dialog.open();

            findComponent(dialog, Checkbox.class, "Dokumente").setValue(true);
            findComponent(dialog, Checkbox.class, "Überweisungen").setValue(false);
            dialog.getOkButton().click();

            assertEquals(Set.of(Backup.RestoreCategory.DOKUMENTE),
                    restoredSelection.get());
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
