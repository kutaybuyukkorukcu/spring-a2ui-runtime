package com.kutaybuyukkorukcu.a2ui.showcase.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.jackson.A2UiWireObjectMapper;
import com.kutaybuyukkorukcu.a2ui.showcase.demo.ShowcaseDemoSurfaces;
import com.kutaybuyukkorukcu.a2ui.showcase.demo.ShowcaseWorkspace;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/demo")
public class DemoSurfaceController {

  private final ShowcaseWorkspace workspace;
  private final ShowcaseDemoSurfaces demoSurfaces;
  private final A2UiWireObjectMapper wireObjectMapper;

  public DemoSurfaceController(
      ShowcaseWorkspace workspace,
      ShowcaseDemoSurfaces demoSurfaces,
      A2UiWireObjectMapper wireObjectMapper) {
    this.workspace = workspace;
    this.demoSurfaces = demoSurfaces;
    this.wireObjectMapper = wireObjectMapper;
  }

  @GetMapping("/records/{id}/open")
  public ResponseEntity<byte[]> open(@PathVariable String id) throws JsonProcessingException {
    if (workspace.findRecord(id).isEmpty()) {
      return ResponseEntity.notFound().build();
    }
    ObjectNode body = wireObjectMapper.createObjectNode();
    body.put("recordId", id);
    body.put("step", ShowcaseDemoSurfaces.STEP_BRIEF);
    body.put("caption", ShowcaseDemoSurfaces.ASSEMBLED_CAPTION);
    body.set("messages", wireObjectMapper.valueToTree(demoSurfaces.assembleCaseBrief()));
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_JSON)
        .body(wireObjectMapper.writeValueAsBytes(body));
  }
}
