package com.devraj2000.coding.ui;

import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public class MainLayout extends AppLayout {
    public MainLayout() {
        addClassName("app-shell");
        H1 brand = new H1("MedCode");
        brand.addClassName("brand");
        Span subtitle = new Span("CODING WORKSPACE");
        subtitle.addClassName("brand-caption");
        HorizontalLayout header = new HorizontalLayout(new DrawerToggle(), brand, subtitle);
        header.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        header.addClassName("app-header");
        addToNavbar(header);

        SideNav nav = new SideNav();
        nav.addItem(new SideNavItem("Overview", "/"));
        nav.addItem(new SideNavItem("Encounters", "/encounters"));
        nav.addItem(new SideNavItem("Coding workspace", "/coding"));
        nav.addItem(new SideNavItem("Documents", "/documents"));
        if (isSuperAdmin()) {
            nav.addItem(new SideNavItem("Admin dashboard", "/admin"));
            nav.addItem(new SideNavItem("User management", "/admin/users"));
            nav.addItem(new SideNavItem("Organisations", "/admin/organisations"));
            nav.addItem(new SideNavItem("Facilities", "/admin/facilities"));
            nav.addItem(new SideNavItem("Audit log", "/admin/audit"));
            nav.addItem(new SideNavItem("Code-set source imports", "/admin/code-sets/import"));
        }
        addToDrawer(nav);
    }

    private boolean isSuperAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated()
            && auth.getAuthorities().stream().anyMatch(a -> "ROLE_SUPER_ADMIN".equals(a.getAuthority()));
    }
}
