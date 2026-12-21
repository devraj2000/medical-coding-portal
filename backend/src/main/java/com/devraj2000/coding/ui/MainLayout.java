package com.devraj2000.coding.ui;

import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.theme.lumo.Lumo;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.FlexComponent;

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
        nav.addItem(new SideNavItem("Administration", "/admin"));
        addToDrawer(nav);
    }
}
