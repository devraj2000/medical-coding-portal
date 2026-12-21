package com.devraj2000.coding.admin;

import com.devraj2000.coding.admin.AdminService.OrganisationRow;
import com.devraj2000.coding.admin.AdminService.UserRow;
import com.devraj2000.coding.ui.MainLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

import java.util.UUID;

@Route(value = "admin/users", layout = MainLayout.class)
@PageTitle("User management | MedCode")
@RolesAllowed("SUPER_ADMIN")
public class UserManagementView extends VerticalLayout {
    private final AdminService service;
    private final Grid<UserRow> grid = new Grid<>(UserRow.class, false);

    public UserManagementView(AdminService service) {
        this.service = service;
        addClassName("page");
        add(new H2("User management"),
            new Paragraph("Create platform users, assign a role and scope organisation-level users to an organisation."));
        TextField name = new TextField("Full name");
        EmailField email = new EmailField("Email");
        PasswordField password = new PasswordField("Initial password (14+ characters)");
        ComboBox<String> role = new ComboBox<>("Role");
        role.setItems("SUPER_ADMIN", "ORG_ADMIN", "FACILITY_ADMIN", "CODER", "REVIEWER");
        role.setValue("CODER");
        ComboBox<OrganisationRow> organisation = new ComboBox<>("Organisation");
        organisation.setItems(service.organisations());
        organisation.setItemLabelGenerator(OrganisationRow::name);
        role.addValueChangeListener(event -> {
            boolean platformRole = "SUPER_ADMIN".equals(event.getValue());
            organisation.setEnabled(!platformRole);
            if (platformRole) organisation.clear();
        });
        Button create = new Button("Create user", event -> {
            try {
                UUID tenantId = organisation.getValue() == null ? null : organisation.getValue().id();
                service.createUser(name.getValue(), email.getValue(), password.getValue(), role.getValue(), tenantId);
                Notification.show("User created.");
                name.clear(); email.clear(); password.clear(); role.setValue("CODER"); organisation.clear();
                refresh();
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE);
            }
        });
        FormLayout form = new FormLayout(name, email, password, role, organisation);
        form.add(create);
        form.setMaxWidth("900px");
        add(form);

        grid.addColumn(UserRow::displayName).setHeader("Name").setAutoWidth(true);
        grid.addColumn(UserRow::email).setHeader("Email").setAutoWidth(true);
        grid.addColumn(UserRow::role).setHeader("Role").setAutoWidth(true);
        grid.addColumn(UserRow::organisation).setHeader("Organisation").setAutoWidth(true);
        grid.addColumn(UserRow::status).setHeader("Status").setAutoWidth(true);
        grid.addComponentColumn(user -> new Button(
            "ACTIVE".equals(user.status()) ? "Disable" : "Enable",
            event -> {
                try {
                    service.setUserStatus(user.id(), "ACTIVE".equals(user.status()) ? "DISABLED" : "ACTIVE");
                    refresh();
                } catch (Exception ex) {
                    Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE);
                }
            })).setHeader("Action");
        grid.setWidthFull();
        add(grid);
        refresh();
    }

    private void refresh() {
        grid.setItems(service.users());
    }
}
