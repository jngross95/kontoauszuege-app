package com.example.kontoauszuege.view;

import com.example.kontoauszuege.service.Backup;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;
import com.vaadin.flow.router.RouterLink;

public class MainLayout extends AppLayout implements AfterNavigationObserver {

    private final Tabs tabs;
    private final Tab tabKontoauszuege;
    private final Tab tabArchivieren;
    private final Tab tabDokumente;
    private final Tab tabUeberweisungen;
    private final Tab tabStammdaten;
    private final transient Backup backup;

    public MainLayout(Backup backup) {
        this.backup = backup;

        tabArchivieren = new Tab(new RouterLink("Archivieren", ArchivierenView.class));
        tabDokumente = new Tab(new RouterLink("Dokumente", DokumenteView.class));
        tabKontoauszuege = new Tab(new RouterLink("Kontoauszüge", KontoauszuegeView.class));
        tabUeberweisungen = new Tab(new RouterLink("Überweisungen", UeberweisungenView.class));
        tabStammdaten   = new Tab(new RouterLink("Stammdaten", StammdatenView.class));
        tabs = new Tabs(tabArchivieren, tabDokumente, tabKontoauszuege, tabUeberweisungen, tabStammdaten);

        H1 title = new H1("Kontoauszüge App");
        title.getStyle()
                .set("font-size", "var(--lumo-font-size-l)")
                .set("margin", "0")
                .set("padding", "0 var(--lumo-space-m)");

        Button backupButton = new Button("Sichern", VaadinIcon.DOWNLOAD.create());
        backupButton.addClickListener(e -> {
            try {
                backup.backup();
                Notification.show("Kontoauszüge wurden gesichert.", 3000,
                                Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Sichern fehlgeschlagen: " + ex.getMessage(), 5000,
                                Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        Button restoreButton = new Button("Restaurieren", VaadinIcon.UPLOAD.create());
        restoreButton.addClickListener(e -> new RestoreDialog(backup).open());

        HorizontalLayout navbar = new HorizontalLayout(title, tabs, backupButton, restoreButton);
        navbar.setAlignItems(FlexComponent.Alignment.CENTER);
        navbar.setWidthFull();
        navbar.expand(tabs);

        addToNavbar(navbar);
    }

    @Override
    public void afterNavigation(AfterNavigationEvent event) {
        String path = event.getLocation().getPath();
        if (path.isEmpty()) {
            tabs.setSelectedTab(tabKontoauszuege);
        } else if (path.equals("ueberweisungen")) {
            tabs.setSelectedTab(tabUeberweisungen);
        } else if (path.equals("stammdaten") || path.equals("bankkontakte") || path.equals("bankkonten")) {
            tabs.setSelectedTab(tabStammdaten);
        } else if (path.equals("archivieren")) {
            tabs.setSelectedTab(tabArchivieren);
        } else if (path.equals("dokumente")) {
            tabs.setSelectedTab(tabDokumente);
        }
    }
}
