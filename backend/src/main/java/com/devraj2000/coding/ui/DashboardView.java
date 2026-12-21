package com.devraj2000.coding.ui;

import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.orderedlayout.*;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

@Route(value = "", layout = MainLayout.class)
@PageTitle("Overview | MedCode")
public class DashboardView extends VerticalLayout {
    public DashboardView() {
        addClassName("page");
        setSpacing(true);
        add(new Span("MONITORING / OVERVIEW"));
        H2 title = new H2("Good morning, coding team");
        Paragraph intro = new Paragraph("A focused view of your clinical coding operations.");
        add(title, intro);

        HorizontalLayout metrics = new HorizontalLayout(
            metric("12", "Open encounters", "Awaiting coding"),
            metric("08", "In progress", "Being reviewed"),
            metric("24", "Ready for review", "Coder submission"),
            metric("96%", "QA agreement", "Illustrative only")
        );
        metrics.addClassName("metric-grid");
        metrics.setWidthFull();
        add(metrics);

        H3 activityTitle = new H3("Your workspace");
        Paragraph activity = new Paragraph("Start with an encounter, review its clinical documents, then validate every code against authoritative references before submission.");
        activity.addClassName("panel-copy");
        add(activityTitle, activity);
        Div notice = new Div(new Strong("Clinical safety notice"), new Paragraph("AI-generated coding candidates are decision support only. A qualified coder must validate code selection, documentation support, sequencing and applicable payer rules."));
        notice.addClassName("notice-panel");
        add(notice);
    }

    private Div metric(String value, String label, String helper) {
        Div card = new Div();
        card.addClassName("metric-card");
        Span number = new Span(value); number.addClassName("metric-value");
        Span name = new Span(label); name.addClassName("metric-label");
        Span hint = new Span(helper); hint.addClassName("metric-hint");
        card.add(number, name, hint);
        return card;
    }

    private Span boldLabel(String text) {
        Span label = new Span(text);
        label.getStyle().set("font-weight", "700");
        return label;
    }
}
