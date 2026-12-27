package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.DecisionModels.DecisionResult;
import com.dellivery.ndr.ai.DecisionModels.Intent;
import com.dellivery.ndr.ai.GeminiConversationService;
import com.dellivery.ndr.ai.GeminiDecisionService;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.PendingAction;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.DeliveryPolicyValidator;
import com.dellivery.ndr.safety.PiiProtectionService;
import com.dellivery.ndr.safety.StopDetectionService;
import com.dellivery.ndr.safety.TemplateCatalogService;
import com.dellivery.ndr.tms.TmsClient;
import com.dellivery.ndr.tms.TmsModels.AddressUpdateRequest;
import com.dellivery.ndr.tms.TmsModels.OptOutRequest;
import com.dellivery.ndr.tms.TmsModels.PaymentModeRequest;
import com.dellivery.ndr.tms.TmsModels.PincodeServiceability;
import com.dellivery.ndr.tms.TmsModels.ReattemptRequest;
import com.dellivery.ndr.tms.TmsModels.RtoRequest;
import com.dellivery.ndr.tms.TmsModels.TmsActionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
@Service
public class InboundTurnOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(InboundTurnOrchestrator.class);

    private static final Pattern ISO_DATE = Pattern.compile("(20\\d{2}-\\d{2}-\\d{2})");
    private static final Pattern PINCODE_INLINE = Pattern.compile("(?<!\\d)([1-9]\\d{5})(?!\\d)");
    private static final Pattern PINCODE_ONLY = Pattern.compile("^\\s*([1-9]\\d{5})\\s*$");
    private static final Pattern DAY_AFTER_TOMORROW_WORD = Pattern.compile(
            "\\b(day\\s*after\\s*tomor+o+w?|parso|parsoon)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOMORROW_WORD = Pattern.compile("\\b(tomor+o+w?|kal)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TODAY_WORD = Pattern.compile("\\b(today|aaj)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NIGHT_WORD = Pattern.compile("\\b(night|noght|nite|raat)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEEKDAY_WORD = Pattern.compile(
            "\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_12H = Pattern.compile(
            "\\b(1[0-2]|0?[1-9])(?::([0-5]\\d))?\\s*(am|pm)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_24H = Pattern.compile(
            "\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b");

    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final MessageRepository messageRepo;
    private final ShipmentEventRepository eventRepo;
    private final RescueOutcomeRepository outcomeRepo;
    private final AiUsageLogRepository aiUsageRepo;
    private final StopDetectionService stopDetector;
    private final PiiProtectionService pii;
    private final DeliveryPolicyValidator policyValidator;
    private final TemplateCatalogService templates;
    private final GeminiDecisionService decisionService;
    private final GeminiConversationService conversationService;
    private final TmsClient tmsClient;
    private final RedisScratchpadService redis;
    private final ObjectMapper objectMapper;
    private final AppProperties props;

    public InboundTurnOrchestrator(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            StopDetectionService stopDetector,
            PiiProtectionService pii,
            DeliveryPolicyValidator policyValidator,
            TemplateCatalogService templates,
            GeminiDecisionService decisionService,
            GeminiConversationService conversationService,
            TmsClient tmsClient,
            RedisScratchpadService redis,
            ObjectMapper objectMapper,
            AppProperties props
    ) {
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
        this.eventRepo = eventRepo;
        this.outcomeRepo = outcomeRepo;
        this.aiUsageRepo = aiUsageRepo;
        this.stopDetector = stopDetector;
        this.pii = pii;
        this.policyValidator = policyValidator;
        this.templates = templates;
        this.decisionService = decisionService;
        this.conversationService = conversationService;
        this.tmsClient = tmsClient;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.props = props;
    }

    @Transactional
    public TurnResponse handleCustomerTurn(TurnRequest request) {
        Shipment shipment = shipmentRepo.findByAwb(request.awb())
                .orElseThrow(() -> new IllegalArgumentException("Shipment not found for AWB: " + request.awb()));
        Conversation conv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(request.awb())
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
            saveMessage(conv, "INBOUND", "CUSTOMER", contentType, "[" + contentType + "_ATTACHMENT_BLOCKED]", null, null, null);
            String reply = templates.nonTextReply();
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", reply, "TPL_NON_TEXT", null, null);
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
            saveMessage(conv, "INBOUND", "CUSTOMER", "TEXT", maskedIn, null, "EXPLICIT_OPT_OUT", BigDecimal.ONE);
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
            saveOutcome(shipment, conv, "RTO_AUTO_MAX_ATTEMPTS", "RTO", key);
            String reply = "Your shipment has exceeded maximum delivery attempts and is being returned to origin (RTO).";
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", reply, "TPL_AUTO_RTO", null, null);
            return new TurnResponse(conv.getId(), shipment.getAwb(), ConversationStatus.RESOLVED.name(),
                    reply, "AUTO_RTO_MAX_ATTEMPTS", 0, replyLang, false, null);
        }

        // Pause automated AI replies during Human Takeover (STOP above already bypassed takeover!)
        if (conv.isHumanTakeover()) {
            log.info("[TURN] Automated reply paused (human takeover active) awb={} convId={}", shipment.getAwb(), conv.getId());
            String maskedIn = "ADDRESS_FORM".equals(contentType)
                    ? "Address form submitted [REDACTED_ADDRESS] (human takeover active)"
                    : pii.redactForAiAndLogs(rawText);
            saveMessage(conv, "INBOUND", "CUSTOMER", contentType, maskedIn, null, null, null);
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
        saveMessage(conv, "INBOUND", "CUSTOMER", "TEXT", redactedText, null, null, null);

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
            conv.setLanguage(replyLang);
        }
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
                conv.setPendingAction(PendingAction.OPT_OUT_DISAMBIGUATION.name());
                conv.setUpdatedAt(Instant.now());
                conversationRepo.save(conv);
                saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_OPT_OUT_DISAMBIGUATION",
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
            conv.setEscalationReason(reason);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            shipment.setStatus("ESCALATED");
            shipmentRepo.save(shipment);
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", closing, "TPL_ESCALATION_CLOSING",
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
                saveMessage(conv, "OUTBOUND", "BOT", "TEXT", reply, "TPL_CONFIRM_CANCELLED", null, null);
                return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                        reply, "ACTION_CANCELLED", aiCalls, replyLang, false, null);
            }
        }

        // Natural-language refusal -> distinct from OPT_OUT -> ask explicit confirmation before /rto
        if (decision.intent() == Intent.REFUSE_DELIVERY) {
            conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
            conv.setPendingAction(PendingAction.RTO.name());
            conv.setPendingActionPayload(writeJson(Map.of("reason", "CUSTOMER_REFUSED")));
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = buildConfirmationPrompt("RTO", replyLang,
                    "Please confirm: do you want us to cancel and return shipment " + shipment.getAwb() + " to origin (RTO)?");
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_RTO",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "CONFIRM_RTO", aiCalls, replyLang, true, PendingAction.RTO.name());
        }

        // Not ordered -> polite family check, never argue, ask confirmation before RTO
        if (decision.intent() == Intent.NOT_ORDERED) {
            conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
            conv.setPendingAction(PendingAction.RTO.name());
            conv.setPendingActionPayload(writeJson(Map.of("reason", "NOT_ORDERED")));
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = "Thank you for letting us know. Could a family member have placed this order? "
                    + "If not, please reply YES to confirm returning shipment " + shipment.getAwb() + " to origin (RTO).";
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_NOT_ORDERED_CONFIRM",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "NOT_ORDERED_CHECK", aiCalls, replyLang, true, PendingAction.RTO.name());
        }

        // Prepaid switch -> ask explicit confirmation before /payment-mode
        if (decision.intent() == Intent.PREPAID_SWITCH) {
            conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
            conv.setPendingAction(PendingAction.PREPAID_SWITCH.name());
            conv.setPendingActionPayload(writeJson(Map.of("mode", "prepaid")));
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = "Please confirm: switch shipment " + shipment.getAwb() + " from COD to prepaid payment mode? Reply YES to confirm.";
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_PREPAID",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "CONFIRM_PREPAID", aiCalls, replyLang, true, PendingAction.PREPAID_SWITCH.name());
        }

        // Free-text address update intent -> if a 6-digit pincode is present, check serviceability and confirm immediately
        if (decision.intent() == Intent.ADDRESS_UPDATE) {
            String inlinePincode = extractInlinePincode(rawText);
            if (inlinePincode != null) {
                return handlePincodeOnlySubmission(shipment, conv, inlinePincode, replyLang, aiCalls);
            }
            conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            String prompt = switch (replyLang) {
                case "hi" -> "धन्यवाद! पता अपडेट करने के लिए कृपया 'Update Address' फॉर्म में घर/फ्लैट नंबर, लैंडमार्क, शहर और 6-अंकों का पिनकोड भरें ताकि हम पहले सेवा उपलब्धता जांच सकें।";
                case "ta" -> "நன்றி! முகவரியை புதுப்பிக்க 'Update Address' படிவத்தில் வீடு/பிளாட் எண், அடையாளம், நகரம் மற்றும் 6 இலக்க பின்கோடை உள்ளிடவும்; முதலில் சேவையைச் சரிபார்ப்போம்.";
                default -> "Thank you! To update your address safely, please submit your house/flat number, landmark, city, and 6-digit pincode using the Update Address form so we can check pincode serviceability first.";
            };
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_ADDRESS_DETAILS_PROMPT",
                    props.getAi().getDecisionModel(), BigDecimal.valueOf(decision.confidence()));
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    prompt, "ADDRESS_UPDATE_DETAILS", aiCalls, replyLang, false, null);
        }

        // Reattempt intent -> validate IST date (today..+3d, no Sunday) and slot before asking confirmation
        if (decision.intent() == Intent.REATTEMPT) {
            String date = extractDate(rawText);
            String slot = extractSlot(rawText);
            if (date != null && slot != null) {
                DeliveryPolicyValidator.ValidationResult vr = policyValidator.validateReattemptDateAndSlot(date, slot);
                if (!vr.valid()) {
                    conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
                    conv.setUpdatedAt(Instant.now());
                    conversationRepo.save(conv);
                    saveMessage(conv, "OUTBOUND", "BOT", "TEXT", vr.reason(), "TPL_INVALID_DATE_SLOT", null, null);
                    return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                            vr.reason(), "INVALID_DATE_OR_SLOT", aiCalls, replyLang, false, null);
                }
                conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
                conv.setPendingAction(PendingAction.REATTEMPT.name());
                conv.setPendingActionPayload(writeJson(Map.of("reattempt_date", date, "slot", slot)));
                conv.setUpdatedAt(Instant.now());
                conversationRepo.save(conv);
                String nightNote = NIGHT_WORD.matcher(rawText).find()
                        ? "Note: night deliveries are not available (slots: morning, afternoon, evening). "
                        : "";
                String prompt = nightNote + "Please confirm: reschedule shipment " + shipment.getAwb()
                        + " for " + date + " (" + slot + " slot)? Reply YES to confirm.";
                saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_REATTEMPT",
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
        saveMessage(conv, "OUTBOUND", "BOT", "TEXT", fallbackOrAiReply, tplKey,
                modelUsed, BigDecimal.valueOf(decision.confidence()));
        return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                fallbackOrAiReply, decision.intent().name(), aiCalls, replyLang, false, null);
    }

    private TurnResponse handleAddressFormSubmission(Shipment shipment, Conversation conv, AddressForm form, String lang) {
        DeliveryPolicyValidator.ValidationResult pinCheck = policyValidator.validatePincodeFormat(form.pincode());
        if (!pinCheck.valid()) {
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", pinCheck.reason(), "TPL_INVALID_PINCODE", null, null);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    pinCheck.reason(), "INVALID_PINCODE", 0, lang, false, null);
        }

        // Mandatory pincode serviceability check BEFORE any /address write!
        PincodeServiceability serviceability = tmsClient.checkPincode(form.pincode().trim());
        if (!serviceability.serviceable()) {
            String warm = templates.unserviceablePincode(form.pincode().trim(), lang);
            saveMessage(conv, "INBOUND", "CUSTOMER", "ADDRESS_FORM",
                    "Address submitted for pincode " + form.pincode().trim() + " (street redacted)", null, null, null);
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", warm, "TPL_UNSERVICEABLE_PINCODE", null, null);
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "PINCODE_UNSERVICEABLE", "POLICY_GATE",
                    "Blocked /address write for unserviceable pincode " + form.pincode().trim());
            conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    warm, "PINCODE_UNSERVICEABLE", 0, lang, false, null);
        }

        saveMessage(conv, "INBOUND", "CUSTOMER", "ADDRESS_FORM",
                "Address form submitted [REDACTED_ADDRESS], pincode=" + form.pincode().trim(), null, null, null);
        conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
        conv.setPendingAction(PendingAction.ADDRESS_UPDATE.name());
        conv.setPendingActionPayload(writeJson(Map.of(
                "line1", form.line1(),
                "landmark", form.landmark() == null ? "" : form.landmark(),
                "city", form.city(),
                "pincode", form.pincode().trim()
        )));
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        String prompt = "Good news! Pincode " + form.pincode().trim()
                + " is serviceable. Please reply YES to confirm updating delivery address for shipment "
                + shipment.getAwb() + ".";
        saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_ADDRESS", null, null);
        return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                prompt, "CONFIRM_ADDRESS", 0, lang, true, PendingAction.ADDRESS_UPDATE.name());
    }

    private TurnResponse handlePincodeOnlySubmission(
            Shipment shipment, Conversation conv, String rawPincode, String lang, int aiCalls
    ) {
        String pincode = rawPincode.trim();
        DeliveryPolicyValidator.ValidationResult pinCheck = policyValidator.validatePincodeFormat(pincode);
        if (!pinCheck.valid()) {
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", pinCheck.reason(), "TPL_INVALID_PINCODE", null, null);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    pinCheck.reason(), "INVALID_PINCODE", aiCalls, lang, false, null);
        }

        // Mandatory pincode serviceability check BEFORE any /address write!
        PincodeServiceability serviceability = tmsClient.checkPincode(pincode);
        if (!serviceability.serviceable()) {
            String warm = templates.unserviceablePincode(pincode, lang);
            saveMessage(conv, "OUTBOUND", "BOT", "TEXT", warm, "TPL_UNSERVICEABLE_PINCODE", null, null);
            recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "PINCODE_UNSERVICEABLE", "POLICY_GATE",
                    "Blocked /address write for unserviceable pincode " + pincode);
            conv.setStatus(ConversationStatus.COLLECTING_DETAILS);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                    warm, "PINCODE_UNSERVICEABLE", aiCalls, lang, false, null);
        }

        String resolvedCity = (serviceability.city() != null && !serviceability.city().isBlank())
                ? serviceability.city().trim()
                : (shipment.getCity() == null ? "" : shipment.getCity());

        conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
        conv.setPendingAction(PendingAction.ADDRESS_UPDATE.name());
        conv.setPendingActionPayload(writeJson(Map.of(
                "line1", "",
                "landmark", "",
                "city", resolvedCity,
                "pincode", pincode
        )));
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        String cityLabel = resolvedCity.isBlank() ? "" : " (" + resolvedCity + ")";
        String prompt = switch (lang) {
            case "hi" -> "बढ़िया खबर! पिनकोड " + pincode + cityLabel + " पर डिलीवरी उपलब्ध है। शिपमेंट "
                    + shipment.getAwb() + " का पिनकोड अपडेट करने की पुष्टि के लिए YES लिखें।";
            case "ta" -> "நல்ல செய்தி! பின்கோடு " + pincode + cityLabel + " இல் டெலிவரி உள்ளது. பார்சல் "
                    + shipment.getAwb() + " பின்கோடை புதுப்பிக்க YES என பதிலளிக்கவும்.";
            default -> "Good news! Pincode " + pincode + cityLabel
                    + " is serviceable. Please reply YES to confirm updating the pincode for shipment "
                    + shipment.getAwb() + ".";
        };
        saveMessage(conv, "OUTBOUND", "BOT", "TEXT", prompt, "TPL_CONFIRM_ADDRESS", null, null);
        return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                prompt, "CONFIRM_ADDRESS", aiCalls, lang, true, PendingAction.ADDRESS_UPDATE.name());
    }

    private boolean isAwaitingPincode(Shipment shipment, Conversation conv) {
        if ("ADDRESS_ISSUE".equalsIgnoreCase(shipment.getReasonCode())) {
            return true;
        }
        return messageRepo.findTop12ByConversationIdOrderByCreatedAtDesc(conv.getId()).stream()
                .anyMatch(m -> "TPL_ADDRESS_PINCODE".equals(m.getTemplateKey()));
    }

    private static String extractBarePincode(String text) {
        if (text == null) return null;
        Matcher m = PINCODE_ONLY.matcher(text);
        return m.matches() ? m.group(1) : null;
    }

    private static String extractInlinePincode(String text) {
        if (text == null) return null;
        Matcher m = PINCODE_INLINE.matcher(text);
        return m.find() ? m.group(1) : null;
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

        conv.setStatus(ConversationStatus.OPTED_OUT);
        conv.setHumanTakeover(false);
        conv.setResolvedAt(Instant.now());
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        saveOutcome(shipment, conv, "OPTED_OUT", "OPT_OUT", key);
        recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "OPTED_OUT", "POLICY_GATE",
                "Permanent opt-out enforced (" + sourceReason + ", key=" + key + ")");

        String closing = templates.optOutClosing(conv.getLanguage());
        saveMessage(conv, "OUTBOUND", "BOT", "TEXT", closing, "TPL_OPT_OUT_CLOSING", null, null);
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
        saveMessage(conv, "OUTBOUND", "BOT", "TEXT", replyMsg, tplKey, null, null);

        return new TurnResponse(conv.getId(), shipment.getAwb(), conv.getStatus().name(),
                replyMsg, route, aiCalls, lang, false, null);
    }

    private void saveOutcome(Shipment shipment, Conversation conv, String outcomeLabel, String actionTaken, String idempotencyKey) {
        List<AiUsageLog> logs = aiUsageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId());
        BigDecimal totalUsd = logs.stream()
                .map(AiUsageLog::getCostUsd)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        RescueOutcome outcome = new RescueOutcome();
        outcome.setShipmentId(shipment.getId());
        outcome.setConversationId(conv.getId());
        outcome.setAwb(shipment.getAwb());
        outcome.setBrandCode(shipment.getBrandCode());
        outcome.setReasonCode(shipment.getReasonCode());
        outcome.setLanguage(conv.getLanguage());
        outcome.setOutcome(outcomeLabel);
        outcome.setActionTaken(actionTaken);
        outcome.setIdempotencyKey(idempotencyKey);
        outcome.setResolutionSeconds(Math.max(0L, Duration.between(conv.getCreatedAt(), Instant.now()).getSeconds()));
        outcome.setTotalAiCostUsd(totalUsd);
        outcome.setTotalAiCalls(logs.size());
        outcomeRepo.save(outcome);
    }

    private void saveMessage(Conversation conv, String dir, String sender, String contentType,
                             String bodyMasked, String tplKey, String model, BigDecimal conf) {
        Message msg = new Message();
        msg.setConversationId(conv.getId());
        msg.setAwb(conv.getAwb());
        msg.setDirection(dir);
        msg.setSenderType(sender);
        msg.setContentType(contentType);
        msg.setBodyMasked(bodyMasked);
        msg.setLanguage(conv.getLanguage());
        msg.setTemplateKey(tplKey);
        msg.setAiModel(model);
        msg.setAiConfidence(conf);
        msg.setCreatedAt(Instant.now());
        messageRepo.save(msg);
        redis.appendConversationTurn(conv.getAwb(), conv.getId(), sender, bodyMasked);
    }

    private void recordEvent(Long shipmentId, Long convId, String awb, String type, String source, String summary) {
        ShipmentEvent ev = new ShipmentEvent();
        ev.setShipmentId(shipmentId);
        ev.setConversationId(convId);
        ev.setAwb(awb);
        ev.setEventType(type);
        ev.setEventSource(source);
        ev.setSummary(summary);
        ev.setCreatedAt(Instant.now());
        eventRepo.save(ev);
    }

    private String extractDate(String text) {
        Matcher m = ISO_DATE.matcher(text);
        if (m.find()) return m.group(1);
        LocalDate today = policyValidator.todayIst();
        if (DAY_AFTER_TOMORROW_WORD.matcher(text).find()) {
            return today.plusDays(2).toString();
        }
        if (TOMORROW_WORD.matcher(text).find()) {
            return today.plusDays(1).toString();
        }
        if (TODAY_WORD.matcher(text).find()) {
            return today.toString();
        }
        Matcher weekdayMatcher = WEEKDAY_WORD.matcher(text);
        if (weekdayMatcher.find()) {
            DayOfWeek target = DayOfWeek.valueOf(weekdayMatcher.group(1).toUpperCase(Locale.ROOT));
            int daysAhead = (target.getValue() - today.getDayOfWeek().getValue() + 7) % 7;
            return today.plusDays(daysAhead).toString();
        }
        return null;
    }

    private static String extractSlot(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("morning") || lower.contains("subah")) return "morning";
        if (lower.contains("afternoon") || lower.contains("dopahar")) return "afternoon";
        if (lower.contains("evening") || lower.contains("shaam")) return "evening";

        Matcher m12 = TIME_12H.matcher(lower);
        if (m12.find()) {
            int hour = Integer.parseInt(m12.group(1));
            String meridiem = m12.group(3).toLowerCase(Locale.ROOT);
            int hour24 = (hour % 12) + ("pm".equals(meridiem) ? 12 : 0);
            return hourToSlot(hour24);
        }

        Matcher m24 = TIME_24H.matcher(lower);
        if (m24.find()) {
            int hour24 = Integer.parseInt(m24.group(1));
            return hourToSlot(hour24);
        }
        return null;
    }

    private static String hourToSlot(int hour24) {
        if (hour24 >= 6 && hour24 <= 11) return "morning";
        if (hour24 >= 12 && hour24 <= 15) return "afternoon";
        if (hour24 >= 16 && hour24 <= 21) return "evening";
        return null;
    }

    private static String buildConfirmationPrompt(String action, String lang, String enDefault) {
        return switch (lang) {
            case "hi" -> "कृपया पुष्टि करें: क्या आप वाकई इस शिपमेंट को वापस (RTO) भेजना चाहते हैं? पुष्टि के लिए YES लिखें।";
            case "ta" -> "தயவுசெய்து உறுதிப்படுத்தவும்: இந்த பார்சலை RTO செய்ய விரும்புகிறீர்களா? YES என பதிலளிக்கவும்.";
            default -> enDefault + " Reply YES to confirm.";
        };
    }

    private String buildRecentRedactedHistory(String awb, Long conversationId) {
        var cached = redis.getRecentConversationTurns(awb, conversationId);
        if (cached.isPresent() && !cached.get().isEmpty()) {
            return String.join("\n", cached.get());
        }
        List<Message> recentDesc = messageRepo.findTop12ByConversationIdOrderByCreatedAtDesc(conversationId);
        if (recentDesc == null || recentDesc.isEmpty()) {
            return "";
        }
        List<String> chronological = new java.util.ArrayList<>(recentDesc.size());
        for (int i = recentDesc.size() - 1; i >= 0; i--) {
            Message m = recentDesc.get(i);
            String formatted = RedisScratchpadService.formatConversationTurn(m.getSenderType(), m.getBodyMasked());
            if (!formatted.isEmpty()) {
                chronological.add(formatted);
            }
        }
        if (!chronological.isEmpty()) {
            redis.replaceConversationTurns(awb, conversationId, chronological);
        }
        return String.join("\n", chronological);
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
