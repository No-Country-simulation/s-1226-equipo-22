from app.main import AiChatResponse
from evals.run import matches_expectations


def test_evaluation_requires_exact_references_and_reasons():
    case = {"intent": "FAQ", "reason": None, "blocks": [{"id": "faq_1"}]}
    body = {
        "request_id": "0192f3a2-0001-7000-8000-000000000010",
        "answer": "Se suman materiales y transporte.",
        "intent": "FAQ",
        "confidence": {"intent": 0.9, "grounding": 0.8, "global": 0.8},
        "used_context_ids": ["faq_1"],
        "escalation_reasons": [],
    }
    assert matches_expectations(case, AiChatResponse.model_validate(body))
    for change in (
        {"used_context_ids": []},
        {"used_context_ids": ["faq_1", "faq_1"]},
        {"used_context_ids": ["faq_2"]},
        {"escalation_reasons": ["LOW_CONFIDENCE"]},
    ):
        assert not matches_expectations(case, AiChatResponse.model_validate(body | change))


def test_evaluation_checks_explicit_missing_context_answer():
    case = {"intent": "PRODUCT_IMPACT", "reason": "NO_CONTEXT_FOUND", "blocks": []}
    response = AiChatResponse.model_validate({
        "request_id": "0192f3a2-0001-7000-8000-000000000010",
        "answer": "No tengo información suficiente para responder esta consulta sobre EcoShop.",
        "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.8, "global": 0.8},
        "used_context_ids": [], "escalation_reasons": ["NO_CONTEXT_FOUND"],
    })
    assert matches_expectations(case, response)
    assert not matches_expectations(case, response.model_copy(update={"answer": "Otra respuesta."}))
