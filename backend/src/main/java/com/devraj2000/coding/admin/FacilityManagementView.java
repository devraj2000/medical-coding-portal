package com.devraj2000.coding.admin;

import com.devraj2000.coding.admin.AdminService.OrganisationRow;
import com.devraj2000.coding.ui.MainLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

@Route(value = "admin/facilities", layout = MainLayout.class)
@PageTitle("Facilities | MedCode")
@RolesAllowed("SUPER_ADMIN")
public class FacilityManagementView extends VerticalLayout {
    public FacilityManagementView(AdminService service) {
        addClassName("page");
        add(new H2("Facility management"),
            new Paragraph("Create facilities under an existing organisation. Facility-level user assignment is reserved for the next access-control increment."));
        ComboBox<OrganisationRow> organisation = new ComboBox<>("Organisation");
        organisation.setItems(service.organisations());
        organisation.setItemLabelGenerator(OrganisationRow::name);
        TextField name = new TextField("Facility name");
        Button create = new Button("Create facility", event -> {
            try {
                service.createFacility(organisation.getValue() == null ? null : organisation.getValue().id(), name.getValue());
                organisation.clear(); name.clear();
                Notification.show("Facility created.");
                grid.setItems(service.facilities());
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE);
            }
        });
        add(new HorizontalLayout(organisation, name, create));
        grid.addColumn(AdminService.FacilityRow::name).setHeader("Facility").setAutoWidth(true);
        grid.addColumn(AdminService.FacilityRow::organisation).setHeader("Organisation").setAutoWidth(true);
        grid.setWidthFull();
        add(grid);
        grid.setItems(service.facilities());
    }
    private final Grid<AdminService.FacilityRow> grid = new Grid<>(AdminService.FacilityRow.class, false);
}
