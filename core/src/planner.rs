use crate::agent::{ActionRisk, PlanStep, StepStatus, ToolKind};

pub fn build_initial_plan(instruction: &str) -> Vec<PlanStep> {
    let lower = instruction.to_lowercase();
    let mut steps = Vec::new();

    steps.push(PlanStep {
        step_id: "step_1".to_string(),
        title: "Observe current screen and UI hierarchy".to_string(),
        tool: ToolKind::ObserveScreen,
        target: "active_window".to_string(),
        parameters_json: "{}".to_string(),
        expected_outcome: "Structured observation captured with visible text and bounds".to_string(),
        risk: ActionRisk::Low,
        status: StepStatus::Pending,
    });

    if lower.contains("translate") || lower.contains("terjemah") {
        steps.push(PlanStep {
            step_id: "step_2".to_string(),
            title: "Translate visible extracted text".to_string(),
            tool: ToolKind::TranslateScreen,
            target: "visible_text".to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Original and translated segments rendered in overlay".to_string(),
            risk: ActionRisk::Low,
            status: StepStatus::Pending,
        });
    } else if lower.contains("http") || lower.contains("browser") || lower.contains("search") || lower.contains("cari") || lower.contains("web") {
        steps.push(PlanStep {
            step_id: "step_2".to_string(),
            title: "Open or navigate target web page".to_string(),
            tool: ToolKind::BrowserOpen,
            target: instruction.to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Target page loaded in browser adapter".to_string(),
            risk: ActionRisk::Low,
            status: StepStatus::Pending,
        });
        steps.push(PlanStep {
            step_id: "step_3".to_string(),
            title: "Extract and verify page content".to_string(),
            tool: ToolKind::BrowserExtract,
            target: "document_body".to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Grounded page summary extracted".to_string(),
            risk: ActionRisk::Low,
            status: StepStatus::Pending,
        });
    } else if lower.contains("tap ") || lower.contains("click ") || lower.contains("klik ") {
        steps.push(PlanStep {
            step_id: "step_2".to_string(),
            title: "Tap target element via Accessibility".to_string(),
            tool: ToolKind::AccessibilityTap,
            target: instruction.to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Target element tapped and UI state updated".to_string(),
            risk: classify_instruction_risk(&lower),
            status: StepStatus::Pending,
        });
    } else if lower.contains("scroll") || lower.contains("gulir") {
        steps.push(PlanStep {
            step_id: "step_2".to_string(),
            title: "Scroll active window".to_string(),
            tool: ToolKind::AccessibilityScroll,
            target: "forward".to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Scrollable container advanced".to_string(),
            risk: ActionRisk::Low,
            status: StepStatus::Pending,
        });
    } else if lower == "back" || lower.contains("go back") || lower.contains("kembali") {
        steps.push(PlanStep {
            step_id: "step_2".to_string(),
            title: "Navigate back via Accessibility".to_string(),
            tool: ToolKind::AccessibilityBack,
            target: "system_back".to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Navigated to previous screen".to_string(),
            risk: ActionRisk::Low,
            status: StepStatus::Pending,
        });
    } else if lower.contains("remember ") || lower.contains("save memory") || lower.contains("ingat ") || lower.contains("catat ") {
        steps.push(PlanStep {
            step_id: "step_2".to_string(),
            title: "Save note to Memory".to_string(),
            tool: ToolKind::SaveMemory,
            target: instruction.to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Entry saved to approved Memory".to_string(),
            risk: ActionRisk::Low,
            status: StepStatus::Pending,
        });
    } else {
        steps.push(PlanStep {
            step_id: "step_2".to_string(),
            title: "Analyze context and synthesize result".to_string(),
            tool: ToolKind::SummarizeContext,
            target: "observation".to_string(),
            parameters_json: "{}".to_string(),
            expected_outcome: "Verified task result grounded in observation".to_string(),
            risk: classify_instruction_risk(&lower),
            status: StepStatus::Pending,
        });
    }

    steps
}

pub fn classify_instruction_risk(lower_instruction: &str) -> ActionRisk {
    let high_impact_keywords = [
        "send", "kirim", "purchase", "buy", "beli", "pay", "bayar",
        "delete", "hapus", "password", "account", "transfer", "submit order",
    ];
    if high_impact_keywords.iter().any(|k| lower_instruction.contains(k)) {
        ActionRisk::HighImpact
    } else {
        ActionRisk::Low
    }
}
