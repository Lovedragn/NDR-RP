package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.DecisionModels.DecisionResult;
import com.dellivery.ndr.ai.DecisionModels.Intent;
import com.dellivery.ndr.ai.GeminiConversationService;
import com.dellivery.ndr.ai.GeminiDecisionService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.entity.domain.ConversationStatus;
import com.dellivery.ndr.entity.domain.LanguageSupport;
import com.dellivery.ndr.entity.domain.PendingAction;
import com.dellivery.ndr.entity.City;
import com.dellivery.ndr.entity.Conversation;
import com.dellivery.ndr.entity.Shipment;
import com.dellivery.ndr.repository.CityRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.LanguageRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.service.safety.DeliveryPolicyValidator;
import com.dellivery.ndr.service.safety.PiiProtectionService;
import com.dellivery.ndr.service.safety.StopDetectionService;
import com.dellivery.ndr.service.safety.TemplateCatalogService;
import com.dellivery.ndr.service.safety.TurnEntityExtractor;
import com.dellivery.ndr.service.tms.TmsClient;
import com.dellivery.ndr.service.tms.TmsModels.AddressUpdateRequest;
import com.dellivery.ndr.service.tms.TmsModels.OptOutRequest;
import com.dellivery.ndr.service.tms.TmsModels.PaymentModeRequest;
import com.dellivery.ndr.service.tms.TmsModels.PincodeServiceability;
import com.dellivery.ndr.service.tms.TmsModels.ReattemptRequest;
import com.dellivery.ndr.service.tms.TmsModels.RtoRequest;
import com.dellivery.ndr.service.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Primary inbound turn orchestrator enforcing the exact safety routing precedence:
 * 1) Already OPTED_OUT -> block outbound
 * 2) Non-text -> "Please reply in text" (0 AI)
 * 3) Explicit STOP / opt-out keyword -> OPTED_OUT + /opt-out (0 AI, beats Human Takeover)
 * 4) attempt_no > max -> auto-RTO (0 AI, zero msgs if opted out)
 * 5) Human Takeover -> pause bot replies (log masked message)
 * 6) PII redaction
 * 7) System One classifier (gemini-decision-2)
 * 8) Java policy validators + explicit confirmation gate + pincode check before /address
 * 9) System Two reply (gemini-3.5-flash-lite) when templates do not suffice
 */
@Slf4j
@Service
public class InboundTurnOrchestrator {

    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final ConversationLedger ledger;
    private final StopDetectionService stopDetector;
    private final PiiProtectionService pii;
    private final DeliveryPolicyValidator policyValidator;
    private final TemplateCatalogService templates;
    private final GeminiDecisionService decisionService;
    private final GeminiConversationService conversationService;
    private final TmsClient tmsClient;
    private final ObjectMapper objectMapper;
    private final AppProperties props;
    private final CityRepository cityRepo;
    private final LanguageRepository languageRepo;
    private final CodeLookupService codeLookup;
    private final ApplicationEventPublisher eventPublisher;

    public InboundTurnOrchestrator(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            ConversationLedger ledger,
            StopDetectionService stopDetector,
            PiiProtectionService pii,
            DeliveryPolicyValidator policyValidator,
            TemplateCatalogService templates,
            GeminiDecisionService decisionService,
            GeminiConversationService conversationService,
            TmsClient tmsClient,
            ObjectMapper objectMapper,
            AppProperties props
    ) {
        this(shipmentRepo, conversationRepo, ledger, stopDetector, pii, policyValidator,
                templates, decisionService, conversationService, tmsClient, objectMapper, props, null, null, null, null);
    }

    public InboundTurnOrchestrator(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            ConversationLedger ledger,
            StopDetectionService stopDetector,
            PiiProtectionService pii,
            DeliveryPolicyValidator policyValidator,
            TemplateCatalogService templates,
            GeminiDecisionService decisionService,
            GeminiConversationService conversationService,
            TmsClient tmsClient,
            ObjectMapper objectMapper,
            AppProperties props,
            CityRepository cityRepo
    ) {
        this(shipmentRepo, conversationRepo, ledger, stopDetector, pii, policyValidator,
                templates, decisionService, conversationService, tmsClient, objectMapper, props, cityRepo, null, null, null);
    }

    public InboundTurnOrchestrator(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            ConversationLedger ledger,
            StopDetectionService stopDetector,
            PiiProtectionService pii,
            DeliveryPolicyValidator policyValidator,
            TemplateCatalogService templates,
            GeminiDecisionService decisionService,
            GeminiConversationService conversationService,
            TmsClient tmsClient,
            ObjectMapper objectMapper,
            AppProperties props,
            CityRepository cityRepo,
            LanguageRepository languageRepo,
            CodeLookupService codeLookup
    ) {
        this(shipmentRepo, conversationRepo, ledger, stopDetector, pii, policyValidator,
                templates, decisionService, conversationService, tmsClient, objectMapper, props, cityRepo, languageRepo, codeLookup, null);
    }

    @Autowired
    public InboundTurnOrchestrator(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            ConversationLedger ledger,
            StopDetectionService stopDetector,
            PiiProtectionService pii,
            DeliveryPolicyValidator policyValidator,
            TemplateCatalogService templates,
            GeminiDecisionService decisionService,
            GeminiConversationService conversationService,
            TmsClient tmsClient,
            ObjectMapper objectMapper,
            AppProperties props,
            CityRepository cityRepo,
            LanguageRepository languageRepo,
            CodeLookupService codeLookup,
            ApplicationEventPublisher eventPublisher
    ) {
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.ledger = ledger;
        this.stopDetector = stopDetector;
        this.pii = pii;
        this.policyValidator = policyValidator;
        this.templates = templates;
        this.decisionService = decisionService;
        this.conversationService = conversationService;
        this.tmsClient = tmsClient;
        this.objectMapper = objectMapper;
        this.props = props;
        this.cityRepo = cityRepo;
        this.languageRepo = languageRepo;
        this.codeLookup = codeLookup;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public TurnResponse handleCustomerTurn(TurnRequest request) {
        Shipment shipment = shipmentRepo.findByAwb(request.awb())
                .orElseThrow(() -> new IllegalArgumentException("Shipment not found for AWB: " + request.awb()));
        Conversation conv = conversationRepo.findFirstByShipmentIdOrderByCreatedAtDesc(shipment.getId())
                .orElseThrow(() -> new IllegalArgumentException("Conversation not found for AWB: " + request.awb()));

        String contentType = request.contentType() == null ? "TEXT" : request.contentType().trim().toUpperCase(Locale.ROOT);
        String rawText = request.text() == null ? "" : request.text().trim();
        log.info("[TURN] Triggered handleCustomerTurn awb={} convId={} status={} contentType={} attemptNo={} optedOut={} takeover={}",
                shipment.getAwb(), conv.getId(), conv.getStatus(), contentType,
                shipment.getAttemptNo(), shipment.isOptedOut(), conv.isHumanTakeover());

        // (1) Already OPTED_OUT -> permanent outbound block (0 AI)
        if (shipment.isOptedOut() || conv.getStatus() == ConversationStatus.OPTED_OUT) {
            log.info("[TURN] Blocked inbound turn for opted-out awb={} convId={}", shipment.getAwb(), conv.getId());
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "MESSAGE_BLOCKED_OPT_OUT", "POLICY_GATE",
                    "Inbound ignored for opted-out shipment; zero outbound messages sent.");
            return new TurnResponse(conv.getId(), shipment.getAwb(), ConversationStatus.OPTED_OUT.name(),
                    null, "OPTED_OUT_BLOCKED", 0, conv.getLanguage(), false, null);
        }

        // (2) Non-text gate -> "Please reply in text" (0 AI, zero media forwarded)
        if (!"TEXT".equals(contentType) && !"ADDRESS_FORM".equals(contentType)) {
            log.info("[TURN] Non-text gate triggered awb={} contentType={} (0 AI)", shipment.getAwb(), contentType);
            saveMessage(shipment, conv, "INBOUND", "CUSTOMER", contentType, "[" + contentType + "_ATTACHMENT_BLOCKED]", null, null, null);
            String reply = templates.nonTextReply();
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", reply, "TPL_NON_TEXT", null, null);
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "NON_TEXT_BLOCKED", "POLICY_GATE",
                    "Non-text customer input rejected with 0 AI calls.");
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    reply, "NON_TEXT_GATE", 0, conv.getLanguage(), false, null);
        }

        // Keep conversation locked to the NDR preferred language unless model switches it mid-chat
        String replyLang = (conv.getLanguage() == null || conv.getLanguage().isBlank()) ? "en" : conv.getLanguage();
        conv.setLastCustomerMessageAt(Instant.now());

        // (3) Explicit STOP / opt-out keyword -> 0 AI, ALWAYS BEATS Human Takeover!
        if ("TEXT".equals(contentType) && stopDetector.isExplicitOptOut(rawText)) {
            log.info("[TURN] Explicit STOP keyword detected awb={} convId={} (beats humanTakeover)", shipment.getAwb(), conv.getId());
            String maskedIn = pii.redactForAiAndLogs(rawText);
            saveMessage(shipment, conv, "INBOUND", "CUSTOMER", "TEXT", maskedIn, null, "EXPLICIT_OPT_OUT", BigDecimal.ONE);
            if (stopDetector.containsRefusalHint(rawText)) {
                recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "REFUSAL_INTENT_LOGGED", "POLICY_GATE",
                        "Customer combined refusal + STOP; enforced OPT_OUT first and logged refusal intent for operator.");
            }
            return executeOptOut(shipment, conv, "EXPLICIT_STOP_KEYWORD");
        }

        // (4) attempt_no > max -> deterministic auto-RTO (0 AI)
        if (shipment.getAttemptNo() > props.getNdr().getMaxAttempts()) {
            String key = "AUTO-RTO-MAX-ATTEMPTS-" + shipment.getAwb();
            log.info("[TURN] Auto-RTO triggered for max attempts awb={} attemptNo={} max={} key={}",
                    shipment.getAwb(), shipment.getAttemptNo(), props.getNdr().getMaxAttempts(), key);
            tmsClient.triggerRto(shipment.getAwb(),
                    new RtoRequest("MAX_ATTEMPTS_EXCEEDED", "Auto RTO after attempt " + shipment.getAttemptNo()), key);
            conv.setStatus(ConversationStatus.RESOLVED);
            conv.setResolvedAt(Instant.now());
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            shipment.setStatus("RTO_INITIATED");
            shipmentRepo.save(shipment);
            notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED);
            saveOutcome(shipment, conv, "RTO_AUTO_MAX_ATTEMPTS", "RTO", key);
            String reply = "Your shipment has exceeded maximum delivery attempts and is being returned to origin (RTO).";
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", reply, "TPL_AUTO_RTO", null, null);
            return new TurnResponse(conv.getId(), shipment.getAwb(), ConversationStatus.RESOLVED.name(),
                    reply, "AUTO_RTO_MAX_ATTEMPTS", 0, replyLang, false, null);
        }

        // Pause automated AI replies during Human Takeover (STOP above already bypassed takeover!)
        if (conv.isHumanTakeover()) {
            log.info("[TURN] Automated reply paused (human takeover active) awb={} convId={}", shipment.getAwb(), conv.getId());
            String maskedIn = "ADDRESS_FORM".equals(contentType)
                    ? "Address form submitted [REDACTED_ADDRESS] (human takeover active)"
                    : pii.redactForAiAndLogs(rawText);
            saveMessage(shipment, conv, "INBOUND", "CUSTOMER", contentType, maskedIn, null, null, null);
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "HUMAN_TAKEOVER_INBOUND", "CUSTOMER",
                    "Customer replied while human takeover is active; automated reply paused.");
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    null, "HUMAN_TAKEOVER_PAUSED", 0, replyLang, false, null);
        }

        // Structured address form (checks pincode serviceability BEFORE /address write)
        if ("ADDRESS_FORM".equals(contentType) && request.addressForm() != null) {
            return handleAddressFormSubmission(shipment, conv, request.addressForm(), replyLang);
        }

        // (5) PII redaction; build bounded redacted history BEFORE persisting current turn so prompts never duplicate it
        String redactedText = pii.redactForAiAndLogs(rawText);
        String recentHistory = buildRecentRedactedHistory(shipment.getAwb(), conv.getId());
        saveMessage(shipment, conv, "INBOUND", "CUSTOMER", "TEXT", redactedText, null, null, null);

        // Fast path: customer replied with a bare 6-digit pincode during an address/pincode conversation
        String barePincode = extractBarePincode(rawText);
        if (barePincode != null && isAwaitingPincode(shipment, conv)) {
            return handlePincodeOnlySubmission(shipment, conv, barePincode, replyLang, 0);
        }

        // (6) Build shared context metadata ONCE per turn for both System One and System Two
        String pending = conv.getPendingAction() == null ? "NONE" : conv.getPendingAction();
        String sharedContext = "status=" + conv.getStatus().name()
                + ", language=" + replyLang
                + ", pending_action=" + pending
                + ", reason=" + shipment.getReasonCode()
                + ", attempt=" + shipment.getAttemptNo();

        // System One classification on redacted text + shared bounded history
        int aiCalls = 0;
        DecisionResult decision = decisionService.classify(
                conv.getId(), shipment.getAwb(), redactedText, conv.getStatus().name(), sharedContext, recentHistory);
        aiCalls++;
        log.info("[TURN] System-One classified awb={} convId={} intent={} conf={} optOut={} refusal={} esc={} genReply={} replyReq={} lang={}",
                shipment.getAwb(), conv.getId(), decision.intent(), decision.confidence(),
                decision.optOutProbability(), decision.refusalProbability(), decision.escalationProbability(),
                decision.generativeReplyProbability(), decision.replyRequiredProbability(), decision.replyLanguage());
        if (decision.replyLanguage() != null && !decision.replyLanguage().isBlank()) {
            replyLang = decision.replyLanguage();
            if (languageRepo != null) {
                languageRepo.ensureLanguage(replyLang, LanguageSupport.label(replyLang));
            }
            conv.setLanguage(replyLang);
        }
        ensureAiClassification(decision.intent().name());
        conv.setLastAiClassification(decision.intent().name());
        conv.setLastAiConfidence(BigDecimal.valueOf(decision.confidence()));

        // High-confidence natural-language opt-out vs uncertain disambiguation
        if (decision.intent() == Intent.OPT_OUT_REQUEST) {
            if (decision.optOutProbability() >= props.getAi().getDecisionConfidenceThreshold()) {
                return executeOptOut(shipment, conv, "AI_OPT_OUT_REQUEST");
            }
            if (decision.optOutProbability() >= props.getAi().getOptOutUncertainThreshold()) {
                String prompt = templates.optOutDisambiguation(replyLang);
                conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
                setPendingAction(conv, PendingAction.OPT_OUT_DISAMBIGUATION.name());
                conv.setUpdatedAt(Instant.now());
                conversationRepo.save(conv);
                saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_OPT_OUT_DISAMBIGUATION",
                        props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
                return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                        prompt, "OPT_OUT_DISAMBIGUATION", aiCalls, replyLang, true, PendingAction.OPT_OUT_DISAMBIGUATION.name());
            }
        }

        // Abusive/angry or explicit human request -> calm closing + ESCALATED (never argue!)
        if (decision.intent() == Intent.ABUSIVE_OR_ANGRY || decision.intent() == Intent.REQUEST_HUMAN) {
            String reason = decision.intent() == Intent.ABUSIVE_OR_ANGRY ? "ABUSIVE_OR_ANGRY" : "CUSTOMER_REQUESTED_HUMAN";
            String closing = templates.escalationClosing(replyLang);
            conv.setStatus(ConversationStatus.ESCALATED);
            ensureEscalationReason(reason);
            conv.setEscalationReason(reason);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            shipment.setStatus("ESCALATED");
            shipmentRepo.save(shipment);
            notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED);
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", closing, "TPL_ESCALATION_CLOSING",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "CONVERSATION_ESCALATED", "AI_GATE",
                    "Escalated calmly due to " + reason);
            return new TurnResponse(conv.getId(), shipment.getAwb(), ConversationStatus.ESCALATED.name(),
                    closing, reason, aiCalls, replyLang, false, null);
        }

        // Handle explicit confirmation responses when WAITING_FOR_CONFIRMATION
        if (conv.getStatus() == ConversationStatus.WAITING_FOR_CONFIRMATION && conv.getPendingAction() != null) {
            if (decision.intent() == Intent.CONFIRM_YES) {
                return executeConfirmedPendingAction(shipment, conv, aiCalls, replyLang);
            }
            if (decision.intent() == Intent.CONFIRM_NO) {
                conv.setPendingAction(null);
                conv.setPendingActionPayload(null);
                conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
                conv.setUpdatedAt(Instant.now());
                conversationRepo.save(conv);
                String reply = "No problem! I have not made any changes. What would you like to do instead?";
                saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", reply, "TPL_CONFIRM_CANCELLED", null, null);
                return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                        reply, "ACTION_CANCELLED", aiCalls, replyLang, false, null);
            }
        }

        // Natural-language refusal -> distinct from OPT_OUT -> ask explicit confirmation before /rto
        if (decision.intent() == Intent.REFUSE_DELIVERY) {
            conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
            setPendingAction(conv, PendingAction.RTO.name());
            conv.setPendingActionPayload(writeJson(Map.of("reason", "CUSTOMER_REFUSED")));
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = buildConfirmationPrompt("RTO", replyLang,
                    "Please confirm: do you want us to cancel and return shipment " + shipment.getAwb() + " to origin (RTO)?");
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_RTO",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "CONFIRM_RTO", aiCalls, replyLang, true, PendingAction.RTO.name());
        }

        // Not ordered -> polite family check, never argue, ask confirmation before RTO
        if (decision.intent() == Intent.NOT_ORDERED) {
            conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
            setPendingAction(conv, PendingAction.RTO.name());
            conv.setPendingActionPayload(writeJson(Map.of("reason", "NOT_ORDERED")));
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = "Thank you for letting us know. Could a family member have placed this order? "
                    + "If not, please reply YES to confirm returning shipment " + shipment.getAwb() + " to origin (RTO).";
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_NOT_ORDERED_CONFIRM",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "NOT_ORDERED_CHECK", aiCalls, replyLang, true, PendingAction.RTO.name());
        }

        // Prepaid switch -> ask explicit confirmation before /payment-mode
        if (decision.intent() == Intent.PREPAID_SWITCH) {
            conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
            setPendingAction(conv, PendingAction.PREPAID_SWITCH.name());
            conv.setPendingActionPayload(writeJson(Map.of("mode", "prepaid")));
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = "Please confirm: switch shipment " + shipment.getAwb() + " from COD to prepaid payment mode? Reply YES to confirm.";
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_PREPAID",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "CONFIRM_PREPAID", aiCalls, replyLang, true, PendingAction.PREPAID_SWITCH.name());
        }

        // Free-text address update intent -> if a 6-digit pincode is present, check serviceability and confirm immediately
        if (decision.intent() == Intent.ADDRESS_UPDATE) {
            String inlinePincode = TurnEntityExtractor.extractInlinePincode(rawText);
            if (inlinePincode != null) {
                return verifyAndStageAddressUpdate(shipment, conv, "", "", null, inlinePincode, replyLang, aiCalls, false);
            }
            conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = templates.addressDetailsPrompt(replyLang);
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_ADDRESS_DETAILS_PROMPT",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "ADDRESS_UPDATE_DETAILS", aiCalls, replyLang, false, null);
        }

        // Reattempt intent -> validate IST date (today..+3d, no Sunday) and slot before asking confirmation
        if (decision.intent() == Intent.REATTEMPT) {
            String date = TurnEntityExtractor.extractDate(rawText, policyValidator.todayIst());
            String slot = TurnEntityExtractor.extractSlot(rawText);
            if (date != null && slot != null) {
                DeliveryPolicyValidator.ValidationResult vr = policyValidator.validateReattemptDateAndSlot(date, slot);
                if (!vr.valid()) {
                    conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
                    conv.setUpdatedAt(Instant.now());
                    conversationRepo.save(conv);
                    saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", vr.reason(), "TPL_INVALID_DATE_SLOT", null, null);
                    return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                            vr.reason(), "INVALID_DATE_OR_SLOT", aiCalls, replyLang, false, null);
                }
                conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
                setPendingAction(conv, PendingAction.REATTEMPT.name());
                conv.setPendingActionPayload(writeJson(Map.of("reattempt_date", date, "slot", slot)));
                conv.setUpdatedAt(Instant.now());
                conversationRepo.save(conv);
                String nightNote = TurnEntityExtractor.mentionsNight(rawText)
                        ? "Note: night deliveries are not available (slots: morning, afternoon, evening). "
                        : "";
                String prompt = nightNote + "Please confirm: reschedule shipment " + shipment.getAwb()
                        + " for " + date + " (" + slot + " slot)? Reply YES to confirm.";
                saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_REATTEMPT",
                        props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
                return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                        prompt, "CONFIRM_REATTEMPT", aiCalls, replyLang, true, PendingAction.REATTEMPT.name());
            }
        }

        // (8.5) No-Reply Turn gate: suppress pure closing acknowledgments without reopening RESOLVED conversations
        double replyRequiredThreshold = props.getAi().getReplyRequiredThreshold();
        if (decision.intent() == Intent.UNKNOWN && decision.shouldSuppressReply(replyRequiredThreshold)) {
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "NO_REPLY_TURN", "AI_GATE",
                    String.format(Locale.ROOT,
                            "Suppressed outbound reply (replyRequiredProbability=%.3f < threshold=%.3f, status=%s).",
                            decision.replyRequiredProbability(),
                            replyRequiredThreshold,
                            conv.getStatus().name()));
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    null, "NO_REPLY_TURN", aiCalls, replyLang, false, null);
        }

        // (9) Gate System Two behind System One needs_generative_reply probability
        conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        String fallbackOrAiReply;
        String tplKey = null;
        String modelUsed = props.getAi().getDecisionModel();
        if (decision.shouldInvokeGenerativeReply(props.getAi().getGenerativeReplyThreshold())) {
            fallbackOrAiReply = conversationService.generateReply(
                    conv.getId(), shipment.getAwb(), replyLang, redactedText,
                    sharedContext + ", intent=" + decision.intent().name(),
                    recentHistory);
            aiCalls++;
            modelUsed = props.getAi().getGenerativeModel();
        } else {
            fallbackOrAiReply = templates.clarificationFallback(replyLang);
            tplKey = "TPL_CLARIFICATION_FALLBACK";
        }
        saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", fallbackOrAiReply, tplKey,
                modelUsed, BigDecimal.valueOf(decision.confidence()));
        return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                fallbackOrAiReply, decision.intent().name(), aiCalls, replyLang, false, null);
    }

    private TurnResponse handleAddressFormSubmission(Shipment shipment, Conversation conv, AddressForm form, String lang) {
        return verifyAndStageAddressUpdate(
                shipment, conv,
                form.line1(), form.landmark() == null ? "" : form.landmark(), form.city(),
                form.pincode(), lang, 0, true);
    }

    private TurnResponse handlePincodeOnlySubmission(
            Shipment shipment, Conversation conv, String rawPincode, String lang, int aiCalls
    ) {
        return verifyAndStageAddressUpdate(shipment, conv, "", "", null, rawPincode, lang, aiCalls, false);
    }

    private TurnResponse verifyAndStageAddressUpdate(
            Shipment shipment,
            Conversation conv,
            String line1,
            String landmark,
            String requestedCity,
            String rawPincode,
            String lang,
            int aiCalls,
            boolean fromForm
    ) {
        String pincode = rawPincode == null ? "" : rawPincode.trim();
        DeliveryPolicyValidator.ValidationResult pinCheck = policyValidator.validatePincodeFormat(pincode);
        if (!pinCheck.valid()) {
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", pinCheck.reason(), "TPL_INVALID_PINCODE", null, null);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    pinCheck.reason(), "INVALID_PINCODE", aiCalls, lang, false, null);
        }

        // Mandatory pincode serviceability check BEFORE any /address write!
        PincodeServiceability serviceability = tmsClient.checkPincode(pincode);
        if (!serviceability.serviceable()) {
            String warm = templates.unserviceablePincode(pincode, lang);
            if (fromForm) {
                saveMessage(shipment, conv, "INBOUND", "CUSTOMER", "ADDRESS_FORM",
                        "Address submitted for pincode " + pincode + " (street redacted)", null, null, null);
            }
            saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", warm, "TPL_UNSERVICEABLE_PINCODE", null, null);
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "PINCODE_UNSERVICEABLE", "POLICY_GATE",
                    "Blocked /address write for unserviceable pincode " + pincode);
            conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    warm, "PINCODE_UNSERVICEABLE", aiCalls, lang, false, null);
        }

        String fallbackCity = shipment.getCity() != null ? shipment.getCity() : "";
        String resolvedCity = (requestedCity != null && !requestedCity.isBlank())
                ? requestedCity
                : (serviceability.city() != null && !serviceability.city().isBlank()
                    ? serviceability.city().trim()
                    : fallbackCity);

        if (fromForm) {
            saveMessage(shipment, conv, "INBOUND", "CUSTOMER", "ADDRESS_FORM",
                    "Address form submitted [REDACTED_ADDRESS], pincode=" + pincode, null, null, null);
        }
        conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
        setPendingAction(conv, PendingAction.ADDRESS_UPDATE.name());
        conv.setPendingActionPayload(writeJson(Map.of(
                "line1", line1,
                "landmark", landmark,
                "city", resolvedCity,
                "pincode", pincode
        )));
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        String prompt;
        if (fromForm) {
            prompt = "Good news! Pincode " + pincode
                    + " is serviceable. Please reply YES to confirm updating delivery address for shipment "
                    + shipment.getAwb() + ".";
        } else {
            String cityLabel = resolvedCity.isBlank() ? "" : " (" + resolvedCity + ")";
            prompt = templates.confirmPincodeUpdate(pincode, cityLabel, shipment.getAwb(), lang);
        }
        saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_ADDRESS", null, null);
        return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                prompt, "CONFIRM_ADDRESS", aiCalls, lang, true, PendingAction.ADDRESS_UPDATE.name());
    }

    private boolean isAwaitingPincode(Shipment shipment, Conversation conv) {
        if ("ADDRESS_ISSUE".equalsIgnoreCase(shipment.getReasonCode())) {
            return true;
        }
        return ledger.hasRecentTemplate(conv.getId(), "TPL_ADDRESS_PINCODE");
    }

    private static String extractBarePincode(String text) {
        return TurnEntityExtractor.extractBarePincode(text);
    }

    private TurnResponse executeOptOut(Shipment shipment, Conversation conv, String sourceReason) {
        String key = "OPT-OUT-" + shipment.getAwb();
        log.info("[TURN] Executing OPT_OUT awb={} convId={} reason={} key={}",
                shipment.getAwb(), conv.getId(), sourceReason, key);
        tmsClient.optOut(shipment.getAwb(), new OptOutRequest("CUSTOMER_CHAT", sourceReason), key);
        shipment.setOptedOut(true);
        shipment.setStatus("OPTED_OUT");
        shipment.setUpdatedAt(Instant.now());
        shipmentRepo.save(shipment);
        notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED);

        conv.setStatus(ConversationStatus.OPTED_OUT);
        conv.setHumanTakeover(false);
        conv.setResolvedAt(Instant.now());
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        saveOutcome(shipment, conv, "OPTED_OUT", "OPT_OUT", key);
        recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "OPTED_OUT", "POLICY_GATE",
                "Permanent opt-out enforced (" + sourceReason + ", key=" + key + ")");

        String closing = templates.optOutClosing(conv.getLanguage());
        saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", closing, "TPL_OPT_OUT_CLOSING", null, null);
        return new TurnResponse(conv.getId(), shipment.getAwb(), ConversationStatus.OPTED_OUT.name(),
                closing, "OPTED_OUT", 0, conv.getLanguage(), false, null);
    }

    private TurnResponse executeConfirmedPendingAction(Shipment shipment, Conversation conv, int aiCalls, String lang) {
        PendingAction action = PendingAction.valueOf(conv.getPendingAction());
        Map<String, String> data = readJsonMap(conv.getPendingActionPayload());
        String key = action.name() + "-" + shipment.getAwb() + "-C" + conv.getId();
        log.info("[TURN] Executing confirmed action awb={} convId={} action={} key={}",
                shipment.getAwb(), conv.getId(), action, key);

        conv.setStatus(ConversationStatus.ACTION_PENDING);
        conversationRepo.save(conv);

        TmsActionResult result;
        String outcomeLabel;
        String confirmMsg;
        String extraAuditNote = "";

        switch (action) {
            case REATTEMPT -> {
                String date = data.get("reattempt_date");
                String slot = data.get("slot");
                result = tmsClient.reattempt(shipment.getAwb(), new ReattemptRequest(date, slot, "Customer confirmed"), key);
                outcomeLabel = "RESCUED_REATTEMPT";
                confirmMsg = "Confirmed! Your reattempt for shipment " + shipment.getAwb() + " is scheduled for " + date + " (" + slot + ").";
            }
            case ADDRESS_UPDATE -> {
                result = tmsClient.updateAddress(shipment.getAwb(),
                        new AddressUpdateRequest(data.get("line1"), data.get("landmark"), data.get("city"), data.get("pincode")), key);
                outcomeLabel = "RESCUED_ADDRESS_UPDATE";
                confirmMsg = "Confirmed! Your delivery address (pincode " + data.get("pincode") + ") has been updated for shipment " + shipment.getAwb() + ".";
            }
            case PREPAID_SWITCH -> {
                result = tmsClient.changePaymentMode(shipment.getAwb(), new PaymentModeRequest("prepaid"), key);
                outcomeLabel = "RESCUED_PREPAID_SWITCH";
                if (result.success()) {
                    shipment.setPaymentMode("PREPAID");
                    String paymentUrl = TmsClient.extractPaymentUrl(result.body());
                    boolean timedOut = false;
                    if (paymentUrl == null) {
                        paymentUrl = waitForPaymentUrl(shipment.getAwb());
                        timedOut = (paymentUrl == null);
                    }
                    confirmMsg = (paymentUrl != null)
                            ? templates.prepaidConfirmedWithLink(shipment.getAwb(), paymentUrl, lang)
                            : templates.prepaidConfirmedPendingLink(shipment.getAwb(), lang);
                    extraAuditNote = " paymentUrlObtained=" + (paymentUrl != null) + " paymentUrlTimedOut=" + timedOut;
                } else {
                    confirmMsg = "";
                }
            }
            case RTO -> {
                result = tmsClient.triggerRto(shipment.getAwb(), new RtoRequest(data.getOrDefault("reason", "CUSTOMER_REFUSED"), "Customer confirmed"), key);
                outcomeLabel = "RTO_CONFIRMED";
                confirmMsg = "Confirmed. Shipment " + shipment.getAwb() + " has been marked for return to origin (RTO).";
            }
            case OPT_OUT_DISAMBIGUATION -> {
                return executeOptOut(shipment, conv, "AI_OPT_OUT_CONFIRMED");
            }
            default -> {
                return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                        "Could not complete action. Please try again.", "ACTION_ERROR", aiCalls, lang, false, null);
            }
        }

        conv.setPendingAction(null);
        conv.setPendingActionPayload(null);
        conv.setStatus(result.success() ? ConversationStatus.RESOLVED : ConversationStatus.ESCALATED);
        conv.setResolvedAt(result.success() ? Instant.now() : null);
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        shipment.setStatus(result.success() ? outcomeLabel : "ACTION_FAILED");
        shipment.setUpdatedAt(Instant.now());
        shipmentRepo.save(shipment);
        notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED);

        if (result.success()) {
            saveOutcome(shipment, conv, outcomeLabel, action.name(), key);
        }
        String replyMsg = result.success()
                ? confirmMsg
                : "Sorry, we could not complete this update right now. Our team has been notified and will follow up shortly.";
        String route = result.success() ? outcomeLabel : "ACTION_FAILED";
        String tplKey = result.success() ? "TPL_ACTION_DONE" : "TPL_ACTION_FAILED";
        recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "TMS_ACTION_" + action.name(), "TMS_CLIENT",
                "Action " + action.name() + " key=" + key + " success=" + result.success() + " status=" + result.statusCode() + extraAuditNote);
        if (result.success()) {
            log.info("[TURN] Confirmed action finished awb={} action={} success=true statusCode={} route={}",
                    shipment.getAwb(), action, result.statusCode(), route);
        } else {
            log.warn("[TURN] Confirmed action failed awb={} action={} statusCode={} error={} body={}",
                    shipment.getAwb(), action, result.statusCode(), result.errorMessage(), result.body());
        }
        saveMessage(shipment, conv, "OUTBOUND", "BOT", "TEXT", replyMsg, tplKey, null, null);

        return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                replyMsg, route, aiCalls, lang, false, null);
    }

    private void setPendingAction(Conversation conv, String pendingAction) {
        if (codeLookup != null) {
            codeLookup.ensurePendingAction(pendingAction);
        }
        conv.setPendingAction(pendingAction);
    }

    private void ensureAiClassification(String classification) {
        if (codeLookup != null) {
            codeLookup.ensureAiClassification(classification);
        }
    }

    private void ensureEscalationReason(String reason) {
        if (codeLookup != null) {
            codeLookup.ensureEscalationReason(reason);
        }
    }

    private void saveOutcome(Shipment shipment, Conversation conv, String outcomeLabel, String actionTaken, String idempotencyKey) {
        ledger.recordOutcome(shipment, conv, outcomeLabel, actionTaken, idempotencyKey);
    }

    private void notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason reason) {
        if (eventPublisher == null) {
            return;
        }
        try {
            eventPublisher.publishEvent(new AnalyticsDirtyEvent(reason));
        } catch (Exception ex) {
            log.warn("[ANALYTICS] Non-blocking analytics dirty notification failed for reason={}: {}", reason, ex.getMessage());
        }
    }

    private void saveMessage(Shipment shipment, Conversation conv, String dir, String sender, String contentType,
                             String bodyMasked, String tplKey, String model, BigDecimal conf) {
        ledger.appendMessage(conv, shipment.getAwb(), dir, sender, contentType, bodyMasked, tplKey, model, conf);
    }

    private void recordEvent(Long shipmentId, Long convId, String awb, String type, String source, String summary) {
        ledger.recordEvent(shipmentId, convId, awb, type, source, summary);
    }

    private String buildConfirmationPrompt(String action, String lang, String enDefault) {
        return templates.confirmRto(enDefault, lang);
    }

    private String buildRecentRedactedHistory(String awb, Long conversationId) {
        return ledger.recentRedactedHistory(awb, conversationId);
    }

    private String waitForPaymentUrl(String awb) {
        long timeoutMs = Math.max(0L, props.getTms().getPaymentUrlWaitTimeoutMs());
        if (timeoutMs == 0L) {
            return null;
        }
        long intervalMs = Math.max(25L, props.getTms().getPaymentUrlPollIntervalMs());
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline && !Thread.currentThread().isInterrupted()) {
            try {
                var shipOpt = tmsClient.getShipment(awb);
                if (shipOpt.isPresent()) {
                    String url = shipOpt.get().paymentUrl();
                    if (url != null && !url.isBlank()) {
                        return url.trim();
                    }
                }
            } catch (Exception ignored) {
                // Keep polling until wait budget expires
            }
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) {
                break;
            }
            try {
                Thread.sleep(Math.min(intervalMs, remaining));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    private String writeJson(Map<String, String> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception ex) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> readJsonMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    public record AddressForm(String line1, String landmark, String city, String pincode) {}

    public record TurnRequest(
            String awb,
            String contentType,
            String text,
            AddressForm addressForm
    ) {}

    public record TurnResponse(
            Long conversationId,
            String awb,
            String status,
            String reply,
            String route,
            int aiCalls,
            String language,
            boolean awaitingConfirmation,
            String pendingAction
    ) {}
}
