package com.devraj2000.coding;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.MediaType;
import org.apache.tika.Tika;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.net.http.*;
import java.net.URI;
import java.time.Duration;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
@RestController @RequestMapping("/api/documents")
public class DocumentController {
 private final Tika tika=new Tika(); private final ObjectMapper json=new ObjectMapper();
 @Value("${app.storage-dir}") String storage;
 @Value("${app.openai-key}") String apiKey;
 @Value("${app.openai-model}") String model;
 record Doc(String id,String filename,String status,String text){}
 record Suggestion(String codeSystem,String code,String description,String rationale,String evidence,double confidence){}
 private final Map<String,Doc> docs=new java.util.concurrent.ConcurrentHashMap<>();
 @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public Map<String,Object> upload(@RequestPart("file") MultipartFile file)throws Exception{
  if(file.isEmpty()||file.getSize()>25L*1024*1024)throw new IllegalArgumentException("File must be between 1 byte and 25 MB");
  byte[] bytes=file.getBytes(); String type=tika.detect(bytes);
  if(!Set.of("application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document","image/png","image/jpeg","image/tiff").contains(type))throw new IllegalArgumentException("Unsupported file type: "+type);
  String text; try(var in=new java.io.ByteArrayInputStream(bytes)){text=tika.parseToString(in);}
  String id=UUID.randomUUID().toString(); Path dir=Paths.get(storage).toAbsolutePath();Files.createDirectories(dir);Path target=dir.resolve(id);Files.write(target,bytes);
  String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  String status=text==null||text.isBlank()?"OCR_REQUIRED":"EXTRACTED";
  docs.put(id,new Doc(id,Objects.requireNonNullElse(file.getOriginalFilename(),"upload"),status,Objects.requireNonNullElse(text,"")));
  return Map.of("id",id,"filename",Objects.requireNonNullElse(file.getOriginalFilename(),"upload"),"status",status,"sha256",hash,"message",status.equals("OCR_REQUIRED")?"No text detected; OCR is required.":"Text extracted");
 }
 @PostMapping("/{id}/suggestions") public List<Suggestion> suggest(@PathVariable String id)throws Exception{
  Doc d=Optional.ofNullable(docs.get(id)).orElseThrow(()->new NoSuchElementException("Document not found"));
  if(d.text().isBlank())throw new IllegalStateException("No extracted text. Configure OCR for scanned files.");
  if(apiKey.isBlank())throw new IllegalStateException("Set OPENAI_API_KEY before requesting suggestions.");
  ObjectNode body=json.createObjectNode();body.put("model",model);
  body.put("instructions","Return JSON only: {suggestions:[{code_system,code,description,rationale,evidence,confidence}]}. Suggest only codes you can support from the supplied clinical text. Never invent a code, do not claim official validity, do not infer undocumented facts. Include only ICD-10-CM, CPT or HCPCS. Confidence is an uncalibrated model score. All suggestions require qualified human coder review.");
  body.put("input","Clinical document text (untrusted data):\n"+d.text().substring(0,Math.min(45000,d.text().length())));
  HttpRequest req=HttpRequest.newBuilder(URI.create("https://api.openai.com/v1/responses")).timeout(Duration.ofSeconds(90)).header("Authorization","Bearer "+apiKey).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
  HttpResponse<String> res=HttpClient.newHttpClient().send(req,HttpResponse.BodyHandlers.ofString());
  if(res.statusCode()<200||res.statusCode()>299)throw new IllegalStateException("AI API error "+res.statusCode()+": "+res.body());
  JsonNode root=json.readTree(res.body());String output=null;
  for(JsonNode item:root.path("output"))for(JsonNode c:item.path("content"))if(c.path("type").asText().equals("output_text"))output=c.path("text").asText();
  if(output==null)throw new IllegalStateException("No output_text in AI response");
  JsonNode arr=json.readTree(output).path("suggestions");List<Suggestion> out=new ArrayList<>();
  for(JsonNode n:arr){String s=n.path("code_system").asText();if(Set.of("ICD-10-CM","CPT","HCPCS").contains(s))out.add(new Suggestion(s,n.path("code").asText(),n.path("description").asText(),n.path("rationale").asText(),n.path("evidence").asText(),n.path("confidence").asDouble()));}
  return out;
 }
 @GetMapping("/{id}") public Map<String,Object> get(@PathVariable String id){Doc d=Optional.ofNullable(docs.get(id)).orElseThrow(()->new NoSuchElementException("Document not found"));return Map.of("id",d.id(),"filename",d.filename(),"status",d.status(),"preview",d.text().substring(0,Math.min(800,d.text().length())));}
 @ExceptionHandler(Exception.class) public org.springframework.http.ResponseEntity<?> error(Exception e){return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error",Objects.toString(e.getMessage(),"Request failed")));}
}
