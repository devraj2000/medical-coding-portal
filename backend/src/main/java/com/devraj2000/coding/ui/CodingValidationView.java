package com.devraj2000.coding.ui;
import com.devraj2000.coding.coding.validation.*;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.orderedlayout.*;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
@Route(value="coding/validation",layout=MainLayout.class)
@PageTitle("Coding validation | MedCode")
public class CodingValidationView extends VerticalLayout {
 public CodingValidationView(CodingValidationService service){
  addClassName("page");add(new H2("Deterministic coding validation"),new Paragraph("Validates code structure, service-date release applicability and approved source-backed rules. A vendor description lookup is not a coding validation."));
  ComboBox<CodeSystem> system=new ComboBox<>("Code system");system.setItems(CodeSystem.values());system.setValue(CodeSystem.ICD10CM);
  DatePicker date=new DatePicker("Date of service");date.setValue(LocalDate.now());
  ComboBox<String> encounter=new ComboBox<>("Encounter type");encounter.setItems("INPATIENT","OUTPATIENT","PROFESSIONAL");encounter.setValue("OUTPATIENT");
  TextArea codes=new TextArea("Codes (one per line, in intended sequence)");codes.setWidthFull();codes.setMinHeight("150px");codes.setPlaceholder("E11.9\\nI10");
  Paragraph status=new Paragraph("No validation performed.");
  Grid<CodingValidationService.Finding> grid=new Grid<>();grid.addColumn(CodingValidationService.Finding::severity).setHeader("Severity");grid.addColumn(CodingValidationService.Finding::ruleId).setHeader("Rule");grid.addColumn(CodingValidationService.Finding::affectedCode).setHeader("Code");grid.addColumn(CodingValidationService.Finding::message).setHeader("Finding");grid.addColumn(f->f.sourceReference()==null?"—":f.sourceReference()).setHeader("Source");grid.setWidthFull();
  Button run=new Button("Validate codes",e->{List<String> selected=Arrays.stream(codes.getValue().split("\\R")).map(String::trim).filter(s->!s.isBlank()).toList();
   var result=service.validate(new CodingValidationService.ValidationRequest(system.getValue(),date.getValue(),encounter.getValue(),selected,selected));
   String release=result.release()==null?"unresolved":result.release().label()+" ("+result.release().effectiveFrom()+" to "+result.release().effectiveThrough()+")";
   status.setText("Status: "+result.status()+" · Release: "+release+" · Rule pack: "+(result.rulePackAvailable()?"loaded":"not loaded")+" · Not a final coding approval.");
   grid.setItems(result.findings());});
  add(new HorizontalLayout(system,date,encounter),codes,run,status,grid);
 }
}
