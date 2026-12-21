package com.devraj2000.coding.admin;

import com.devraj2000.coding.ui.MainLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

@Route(value = "admin/audit", layout = MainLayout.class)
@PageTitle("Audit log | MedCode")
@RolesAllowed("SUPER_ADMIN")
public class AuditLogView extends VerticalLayout {
    public AuditLogView(AdminService service) {
        addClassName("page");
        add(new H2("Administrative audit log"),
            new Paragraph("Most recent 250 administrative events. This log is append-only through the application service; database-level retention and tamper-evidence controls must be configured for production."));
        Grid<AdminService.AuditRow> grid = new Grid<>(AdminService.AuditRow.class, false);
        grid.addColumn(AdminService.AuditRow::createdAt).setHeader("Time").setAutoWidth(true);
        grid.addColumn(AdminService.AuditRow::actor).setHeader("Actor").setAutoWidth(true);
        grid.addColumn(AdminService.AuditRow::action).setHeader("Action").setAutoWidth(true);
        grid.addColumn(AdminService.AuditRow::targetType).setHeader("Target").setAutoWidth(true);
        grid.addColumn(AdminService.AuditRow::targetId).setHeader("Target ID").setAutoWidth(true);
        grid.addColumn(AdminService.AuditRow::details).setHeader("Details").setFlexGrow(1);
        grid.setItems(service.auditLogs());
        grid.setWidthFull();
        add(grid);
    }
}
