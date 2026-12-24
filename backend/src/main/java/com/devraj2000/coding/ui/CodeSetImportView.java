package com.devraj2000.coding.ui;

import com.devraj2000.coding.coding.validation.CodeSetImportService;
import jakarta.annotation.security.RolesAllowed;
import com.devraj2000.coding.coding.validation.CodeSystem;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.receivers.MemoryBuffer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import java.io.IOException;
import java.time.LocalDate;
import java.util.UUID;

/** Privileged source-data staging screen. Staging and approval are deliberately separate. */
@Route(value = "admin/code-sets/import", layout = MainLayout.class)
@RolesAllowed({"SUPER_ADMIN", "SYSTEM_ADMIN"})
@PageTitle("Code-set source imports | MedCode")
public class CodeSetImportView extends VerticalLayout {
    private final CodeSetImportService imports;
    private final ComboBox<CodeSystem> system = new ComboBox<>("Code system");
    private final TextField version = new TextField("Source version");
    private UUID releaseId;
    private byte[] codeSource;
    private String codeFilename;
    private byte[] ruleSource;
    private String ruleFilename;

    public CodeSetImportView(CodeSetImportService imports) {
        this.imports=imports;
        addClassName("page");
        add(new H2("Governed code-set source ingestion"),
            new Paragraph("Upload source-derived UTF-8 CSV interchange files. Every row must retain its official source reference. A different administrator must approve each staged batch. CPT requires an AMA-authorised licence."));
        system.setItems(CodeSystem.values());system.setValue(CodeSystem.ICD10CM);
        TextField label=new TextField("Release label");
        TextField authority=new TextField("Source authority");
        authority.setValue("CMS / NCHS");
        DatePicker from=new DatePicker("Effective from");
        DatePicker through=new DatePicker("Effective through");
        ComboBox<String> licence=new ComboBox<>("Licence class");
        licence.setItems("PUBLIC","LICENSED","CUSTOMER_LICENSED");licence.setValue("PUBLIC");
        Button create=new Button("Register release",event->{
            try{
                releaseId=imports.createRelease(system.getValue(),label.getValue(),from.getValue(),through.getValue(),
                    authority.getValue(),version.getValue(),licence.getValue());
                Notification.show("Release registered: "+releaseId,5000,Notification.Position.MIDDLE);
            }catch(Exception ex){Notification.show("Release registration failed: "+safeMessage(ex),5000,Notification.Position.MIDDLE);}
        });
        add(system,label,authority,version,from,through,licence,create);

        MemoryBuffer codesBuffer=new MemoryBuffer();
        Upload codesUpload=new Upload(codesBuffer);
        codesUpload.setAcceptedFileTypes(".csv","text/csv",".txt","text/plain",".zip","application/zip");
        codesUpload.setMaxFiles(1);codesUpload.setMaxFileSize(50*1024*1024);
        codesUpload.addSucceededListener(e->{codeFilename=e.getFileName();try{codeSource=codesBuffer.getInputStream().readAllBytes();Notification.show("Code source uploaded: "+codeFilename);}catch(IOException ex){Notification.show("Could not read uploaded code source.");}});
        Button stageCodes=new Button("Stage code catalogue",event->stage("CODES"));
        add(new H2("1. Code catalogue"),new Paragraph("Upload the official CMS HCPCS quarterly ZIP (ANWEB member is ingested natively), normalized CSV for other licensed code sets, or the CMS ICD-10-CM/PCS fixed-width order .txt file. CPT/ADA copyrighted descriptions are not imported from HCPCS packages."),codesUpload,stageCodes);

        MemoryBuffer rulesBuffer=new MemoryBuffer();
        Upload rulesUpload=new Upload(rulesBuffer);
        rulesUpload.setAcceptedFileTypes(".csv","text/csv");
        rulesUpload.setMaxFiles(1);rulesUpload.setMaxFileSize(50*1024*1024);
        rulesUpload.addSucceededListener(e->{ruleFilename=e.getFileName();try{ruleSource=rulesBuffer.getInputStream().readAllBytes();Notification.show("Rule source uploaded: "+ruleFilename);}catch(IOException ex){Notification.show("Could not read uploaded rule source.");}});
        Button stageRules=new Button("Stage coding rules",event->stage("RULES"));
        add(new H2("2. Source-backed rules"),new Paragraph("Required CSV columns: rule_type, code, rule_text, source_reference. Optional fields: related_code, required_code, sequence_before_code, compatibility_allowed."),rulesUpload,stageRules);

        TextField batchId=new TextField("Staged batch UUID");
        Button approve=new Button("Approve staged batch (second administrator)",event->{
            try{imports.approveBatch(UUID.fromString(batchId.getValue()));Notification.show("Batch approved and published to the deterministic catalogue.",5000,Notification.Position.MIDDLE);}
            catch(Exception ex){Notification.show("Approval blocked: "+safeMessage(ex),5000,Notification.Position.MIDDLE);}
        });
        add(new H2("3. Independent approval"),batchId,approve,
            new Paragraph("Stage both code and rule batches before approving the code batch. The uploader cannot approve their own batch. No AI-generated rules are accepted."));
    }

    private void stage(String kind){
        if(releaseId==null){Notification.show("Register a release first.");return;}
        try{
            UUID batch;
            if("CODES".equals(kind)){
                if(codeSource==null)throw new IllegalStateException("Upload the code catalogue first.");
                if(codeFilename.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
                    if(system.getValue()!=CodeSystem.HCPCS)
                        throw new IllegalArgumentException("CMS quarterly ZIP ingestion is currently for HCPCS releases only.");
                    batch=imports.stageCmsHcpcsArchive(releaseId,codeFilename,codeSource);
                } else if(codeFilename.toLowerCase(java.util.Locale.ROOT).endsWith(".txt")) {
                    if(system.getValue()!=CodeSystem.ICD10CM && system.getValue()!=CodeSystem.ICD10PCS)
                        throw new IllegalArgumentException("CMS order TXT files are supported for ICD-10-CM and ICD-10-PCS only.");
                    batch=imports.stageCmsIcdOrderFile(releaseId,codeFilename,codeSource,system.getValue(),version.getValue());
                } else batch=imports.stageCodes(releaseId,codeFilename,codeSource);
            }else{
                if(ruleSource==null)throw new IllegalStateException("Upload the rule file first.");
                batch=imports.stageRules(releaseId,ruleFilename,ruleSource);
            }
            Notification.show(kind+" batch staged: "+batch,7000,Notification.Position.MIDDLE);
        }catch(Exception ex){Notification.show("Source staging failed: "+safeMessage(ex),5000,Notification.Position.MIDDLE);}
    }
    private static String safeMessage(Exception ex){
        String m=ex.getMessage();return m==null?"Check source format and administrator permissions.":m.substring(0,Math.min(180,m.length()));
    }
}
