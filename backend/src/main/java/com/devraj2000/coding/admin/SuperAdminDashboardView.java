package com.devraj2000.coding.admin;

import com.devraj2000.coding.ui.MainLayout;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

import java.util.Map;

@Route(value = "admin", layout = MainLayout.class)
@PageTitle("Super Admin | MedCode")
@RolesAllowed("SUPER_ADMIN")
public class SuperAdminDashboardView extends VerticalLayout {
    public SuperAdminDashboardView(AdminService adminService) {
        addClassName("page");
        setSpacing(true);
        add(new Span("PLATFORM / ADMINISTRATION"), new H2("Super Admin dashboard"),
            new Paragraph("Global administration across organisations, facilities and application users."));
        Map<String, Long> counts = adminService.dashboardCounts();
        HorizontalLayout metrics = new HorizontalLayout(
            metric(counts.get("users"), "Total users"),
            metric(counts.get("activeUsers"), "Active users"),
            metric(counts.get("organisations"), "Organisations"),
            metric(counts.get("facilities"), "Facilities"),
            metric(counts.get("auditEvents"), "Audit events"));
        metrics.setWidthFull();
        metrics.addClassName("metric-grid");
        add(metrics);
        add(new H3("Administration workspace"),
            new Paragraph("Use the Administration navigation to manage users, organisations, facilities and review the administrative audit trail."),
            new Paragraph("Security note: Super Admin access is platform-wide. Use it only for platform administration; clinical records remain subject to separate tenant and purpose-of-use controls."));
    }

    private VerticalLayout metric(long value, String label) {
        VerticalLayout card = new VerticalLayout(new H2(Long.toString(value)), new Span(label));
        card.addClassName("metric-card");
        card.setPadding(true);
        card.setSpacing(false);
        return card;
    }
}
