package com.kutaybuyukkorukcu.a2ui.showcase.config;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage.ComponentDefinition;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.A2UiFixedSurfaceSpec;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.A2UiSurfaceSpec;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.A2UiTemplateCustomizer;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.A2UiTemplateDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Host-registered templates. Walkthrough assemble: {@code case-brief}, {@code ops-approval},
 * {@code change-outcome} ($0). {@code change-intake} stays for template-mode smoke; it is not a
 * selectable record.
 */
@Configuration
public class ShowcaseTemplateConfiguration {

  public static final String CHANGE_INTAKE = "change-intake";
  public static final String CASE_BRIEF = "case-brief";
  public static final String OPS_APPROVAL = "ops-approval";
  public static final String CHANGE_OUTCOME = "change-outcome";

  @Bean
  public A2UiTemplateCustomizer opsChangeTemplateCustomizer() {
    return builder -> {
      builder.register(changeIntakeDefinition());
      builder.register(caseBriefDefinition());
      builder.register(opsApprovalDefinition());
      builder.register(changeOutcomeDefinition());
    };
  }

  private static A2UiTemplateDefinition changeIntakeDefinition() {
    A2UiSurfaceSpec spec = changeIntakeSpec();
    return new A2UiTemplateDefinition(
        CHANGE_INTAKE,
        "Known change intake — capture service, change type, and summary before approval",
        spec.requiredSlots(),
        spec.optionalSlots(),
        ShowcaseTemplateConfiguration::changeIntakeSpec);
  }

  private static A2UiTemplateDefinition caseBriefDefinition() {
    A2UiSurfaceSpec spec = caseBriefSpec();
    return new A2UiTemplateDefinition(
        CASE_BRIEF,
        "Known case brief — host facts already in hand; compose only what is still unknown",
        spec.requiredSlots(),
        spec.optionalSlots(),
        ShowcaseTemplateConfiguration::caseBriefSpec);
  }

  private static A2UiTemplateDefinition opsApprovalDefinition() {
    A2UiSurfaceSpec spec = opsApprovalSpec();
    return new A2UiTemplateDefinition(
        OPS_APPROVAL,
        "Change approval — summarize the proposed write, show risk, and gate Approve/Reject",
        spec.requiredSlots(),
        spec.optionalSlots(),
        ShowcaseTemplateConfiguration::opsApprovalSpec);
  }

  private static A2UiTemplateDefinition changeOutcomeDefinition() {
    A2UiSurfaceSpec spec = changeOutcomeSpec();
    return new A2UiTemplateDefinition(
        CHANGE_OUTCOME,
        "Change outcome — ledger-backed result after the host write gate",
        spec.requiredSlots(),
        spec.optionalSlots(),
        ShowcaseTemplateConfiguration::changeOutcomeSpec);
  }

  private static A2UiSurfaceSpec changeIntakeSpec() {
    return A2UiFixedSurfaceSpec.builder(CHANGE_INTAKE, "root")
        .requiredSlots(
            "title",
            "intro",
            "serviceLabel",
            "changeTypeLabel",
            "summaryLabel",
            "submitLabel",
            "service",
            "changeType",
            "summary")
        .components(ShowcaseTemplateConfiguration::changeIntakeComponents)
        .build();
  }

  private static A2UiSurfaceSpec caseBriefSpec() {
    return A2UiFixedSurfaceSpec.builder(CASE_BRIEF, "root")
        .requiredSlots("title", "flags", "knownFacts", "whyCompose", "continueLabel", "recordId")
        .components(ShowcaseTemplateConfiguration::caseBriefComponents)
        .build();
  }

  private static A2UiSurfaceSpec opsApprovalSpec() {
    return A2UiFixedSurfaceSpec.builder(OPS_APPROVAL, "root")
        .requiredSlots("title", "summary", "risk", "approveLabel", "changeId")
        .optionalSlots("rejectLabel", "meta")
        .components(ShowcaseTemplateConfiguration::opsApprovalComponents)
        .build();
  }

  private static A2UiSurfaceSpec changeOutcomeSpec() {
    return A2UiFixedSurfaceSpec.builder(CHANGE_OUTCOME, "root")
        .requiredSlots("title", "body")
        .optionalSlots("meta", "rollback")
        .components(ShowcaseTemplateConfiguration::changeOutcomeComponents)
        .build();
  }

  private static List<ComponentDefinition> changeIntakeComponents(Map<String, String> slots) {
    return List.of(
        column(
            "root",
            List.of("title_txt", "intro_txt", "service_field", "type_field", "summary_field", "submit_btn")),
        text("title_txt", "/title", "body"),
        text("intro_txt", "/intro", "caption"),
        textField("service_field", "/serviceLabel", "/service", "shortText"),
        textField("type_field", "/changeTypeLabel", "/changeType", "shortText"),
        textField("summary_field", "/summaryLabel", "/summary", "longText"),
        button(
            "submit_btn",
            "submit_label_txt",
            "submit_change",
            Map.of(
                "service", "/service",
                "changeType", "/changeType",
                "summary", "/summary")),
        text("submit_label_txt", "/submitLabel", null));
  }

  private static List<ComponentDefinition> caseBriefComponents(Map<String, String> slots) {
    return List.of(
        column(
            "root",
            List.of("title_txt", "flags_txt", "known_txt", "why_txt", "capture_btn")),
        text("title_txt", "/title", "body"),
        text("flags_txt", "/flags", "caption"),
        text("known_txt", "/knownFacts", "body"),
        text("why_txt", "/whyCompose", "body"),
        button(
            "capture_btn",
            "capture_label_txt",
            "capture_remaining",
            Map.of("recordId", "/recordId")),
        text("capture_label_txt", "/continueLabel", null));
  }

  private static List<ComponentDefinition> opsApprovalComponents(Map<String, String> slots) {
    boolean hasReject = hasSlotValue(slots, "rejectLabel");
    boolean hasMeta = hasSlotValue(slots, "meta");

    List<String> children = new ArrayList<>();
    children.add("title_txt");
    if (hasMeta) {
      children.add("meta_txt");
    }
    children.add("summary_txt");
    children.add("risk_txt");
    children.add("approve_btn");
    if (hasReject) {
      children.add("reject_btn");
    }

    List<ComponentDefinition> components = new ArrayList<>();
    components.add(column("root", children));
    components.add(text("title_txt", "/title", "body"));
    if (hasMeta) {
      components.add(text("meta_txt", "/meta", "caption"));
    }
    components.add(text("summary_txt", "/summary", "body"));
    components.add(text("risk_txt", "/risk", "caption"));
    Map<String, String> decisionContext = Map.of("changeId", "/changeId");
    components.add(button("approve_btn", "approve_label_txt", "approve", decisionContext));
    components.add(text("approve_label_txt", "/approveLabel", null));
    if (hasReject) {
      components.add(button("reject_btn", "reject_label_txt", "reject", decisionContext));
      components.add(text("reject_label_txt", "/rejectLabel", null));
    }
    return List.copyOf(components);
  }

  private static List<ComponentDefinition> changeOutcomeComponents(Map<String, String> slots) {
    boolean hasMeta = hasSlotValue(slots, "meta");
    boolean hasRollback = hasSlotValue(slots, "rollback");

    List<String> children = new ArrayList<>();
    children.add("title_txt");
    if (hasMeta) {
      children.add("meta_txt");
    }
    children.add("body_txt");
    if (hasRollback) {
      children.add("rollback_txt");
    }

    List<ComponentDefinition> components = new ArrayList<>();
    components.add(column("root", children));
    components.add(text("title_txt", "/title", "body"));
    if (hasMeta) {
      components.add(text("meta_txt", "/meta", "caption"));
    }
    components.add(text("body_txt", "/body", "body"));
    if (hasRollback) {
      components.add(text("rollback_txt", "/rollback", "caption"));
    }
    return List.copyOf(components);
  }

  private static boolean hasSlotValue(Map<String, String> slots, String key) {
    if (slots == null) {
      return false;
    }
    String value = slots.get(key);
    return value != null && !value.isBlank();
  }

  private static ComponentDefinition column(String id, List<String> childIds) {
    Map<String, Object> props = new LinkedHashMap<>();
    props.put("children", childIds);
    props.put("justify", "start");
    return new ComponentDefinition(id, "Column", props);
  }

  private static ComponentDefinition text(String id, String path, String variant) {
    Map<String, Object> props = new LinkedHashMap<>();
    props.put("text", Map.of("@path", path));
    if (variant != null) {
      props.put("variant", variant);
    }
    return new ComponentDefinition(id, "Text", props);
  }

  private static ComponentDefinition textField(
      String id, String labelPath, String valuePath, String variant) {
    Map<String, Object> props = new LinkedHashMap<>();
    props.put("label", Map.of("@path", labelPath));
    props.put("value", Map.of("@path", valuePath));
    props.put("variant", variant);
    return new ComponentDefinition(id, "TextField", props);
  }

  private static ComponentDefinition button(
      String id, String childId, String actionName, Map<String, String> contextPaths) {
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("name", actionName);
    if (contextPaths != null && !contextPaths.isEmpty()) {
      Map<String, Object> context = new LinkedHashMap<>();
      contextPaths.forEach((key, path) -> context.put(key, Map.of("@path", path)));
      event.put("context", context);
    }
    Map<String, Object> props = new LinkedHashMap<>();
    props.put("child", childId);
    props.put("variant", "primary");
    props.put("action", Map.of("event", event));
    return new ComponentDefinition(id, "Button", props);
  }
}
