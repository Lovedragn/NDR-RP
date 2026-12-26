package com.dellivery.ndr.safety;

import com.dellivery.ndr.domain.NdrReasonCode;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;

/**
 * Friendly, promise-free starter, reminder, and safety-gate templates across
 * English, Hindi, Hinglish, and Tamil.
 */
@Service
public class TemplateCatalogService {

    public static final String NON_TEXT_REPLY = "Please reply in text";

    private static final String DEFAULT_BRAND = "your";
    private static final String DEFAULT_AWB = "N/A";

    private record LocalizedText(String en, String hi, String hinglish, String ta) {
        String get(String language) {
            return switch (language == null ? "en" : language) {
                case "hi" -> hi;
                case "hinglish" -> hinglish;
                case "ta" -> ta;
                default -> en;
            };
        }

        String format(String language, Object... args) {
            return String.format(get(language), args);
        }
    }

    private static final LocalizedText STOP_FOOTER = new LocalizedText(
            "Reply STOP anytime to pause updates.",
            "अपडेट बंद करने के लिए कभी भी STOP लिखें।",
            "Updates band karne ke liye kabhi bhi STOP reply karein.",
            "செய்திகளை நிறுத்த எப்போது வேண்டுமானாலும் STOP என அனுப்பவும்."
    );

    private static final LocalizedText DEFAULT_STARTER = new LocalizedText(
            "Hi! We missed you with your %s order (%s) today — happy to try again! Which day and slot (morning, afternoon, or evening) works best for you?",
            "नमस्ते! आज %s का आपका ऑर्डर (%s) आप तक नहीं पहुँच पाया — हम दोबारा आने के लिए तैयार हैं। आपके लिए कौन सा दिन और स्लॉट (morning/afternoon/evening) ठीक रहेगा?",
            "Namaste! Aaj %s ka aapka order (%s) aap tak nahi pahunch paaya — hum dobara aane ke liye ready hain. Aapke liye kaun sa din aur slot (morning/afternoon/evening) best rahega?",
            "வணக்கம்! இன்று உங்கள் %s ஆர்டர் (%s) உங்களை அடைய முடியவில்லை — மீண்டும் முயற்சிக்கத் தயார். எந்த நாள் மற்றும் நேரம் (morning/afternoon/evening) உங்களுக்கு வசதியானது?"
    );

    private static final Map<String, LocalizedText> STARTERS = Map.of(
            "TPL_ADDRESS_LANDMARK", new LocalizedText(
                    "Hi! Our delivery partner wants to bring your %s order (%s) smoothly. Could you share a nearby landmark to help find your spot?",
                    "नमस्ते! हमारे डिलीवरी पार्टनर %s का आपका ऑर्डर (%s) आसानी से पहुँचाना चाहते हैं। क्या आप पास का कोई लैंडमार्क बता सकते हैं?",
                    "Namaste! Hamare delivery partner %s ka aapka order (%s) aasaani se pahunchana chahte hain. Kya aap paas ka koi landmark bata sakte hain?",
                    "வணக்கம்! உங்கள் %s ஆர்டரை (%s) எளிதாக வழங்க விரும்புகிறோம். அருகிலுள்ள ஒரு அடையாளத்தை (கோவில்/கடை) பகிர முடியுமா?"
            ),
            "TPL_ADDRESS_PINCODE", new LocalizedText(
                    "Hi! Let's make sure your %s order (%s) heads to the right area. Could you double-check and share your 6-digit pincode?",
                    "नमस्ते! हम चाहते हैं कि आपका %s ऑर्डर (%s) सही जगह पहुँचे। क्या आप अपना सही 6-अंकों का पिनकोड बता सकते हैं?",
                    "Namaste! Hum chahte hain ki aapka %s order (%s) sahi jagah pahunche. Kya aap apna sahi 6-digit pincode share kar sakte hain?",
                    "வணக்கம்! உங்கள் %s ஆர்டர் (%s) சரியான இடத்திற்கு வர வேண்டும். உங்கள் சரியான 6 இலக்க பின்கோடை பகிர முடியுமா?"
            ),
            "TPL_ADDRESS_INCOMPLETE", new LocalizedText(
                    "Hi! We're almost ready to get your %s order (%s) to you. Could you share your house/flat number and building or street name?",
                    "नमस्ते! आपका %s ऑर्डर (%s) आप तक पहुँचाने के लिए बस थोड़ी सी जानकारी चाहिए। क्या आप घर/फ्लैट नंबर और बिल्डिंग या गली का नाम बता सकते हैं?",
                    "Namaste! Aapka %s order (%s) aap tak pahunchane ke liye bas thodi si detail chahiye. Kya aap house/flat number aur building ya street name share kar sakte hain?",
                    "வணக்கம்! உங்கள் %s ஆர்டரை (%s) வழங்க ஒரு சிறிய விவரம் போதும். வீடு/பிளாட் எண் மற்றும் தெரு அல்லது கட்டிடப் பெயரை பகிர முடியுமா?"
            ),
            "TPL_COD_PREPAID_SWITCH", new LocalizedText(
                    "Hi! To make receiving your %s COD order (%s) super easy, would you like to switch it to online/UPI payment?",
                    "नमस्ते! %s के अपने COD ऑर्डर (%s) की डिलीवरी और आसान बनाने के लिए, क्या आप इसे ऑनलाइन/UPI पेमेंट में बदलना चाहेंगे?",
                    "Namaste! %s ke apne COD order (%s) ki delivery aur easy banane ke liye, kya aap ise online/UPI (prepaid) mein switch karna chahenge?",
                    "வணக்கம்! உங்கள் %s COD ஆர்டரை (%s) இன்னும் எளிதாகப் பெற ஆன்லைன்/UPI கட்டணத்திற்கு மாற்ற விரும்புகிறீர்களா?"
            ),
            "TPL_COD_CASH_REATTEMPT", new LocalizedText(
                    "Hi! For your %s COD order (%s), would you like to reschedule another delivery day or switch to prepaid/UPI payment?",
                    "नमस्ते! %s के आपके COD ऑर्डर (%s) के लिए, क्या आप किसी और दिन दोबारा डिलीवरी शेड्यूल करना चाहेंगे या प्रीपेड/UPI पेमेंट में बदलना चाहेंगे?",
                    "Namaste! %s ke aapke COD order (%s) ke liye, kya aap kisi aur din delivery reschedule karna chahenge ya prepaid/UPI payment mein switch karna chahenge?",
                    "வணக்கம்! உங்கள் %s COD ஆர்டருக்கு (%s), வேறு ஒரு நாள் மீண்டும் டெலிவரி செய்ய வேண்டுமா அல்லது ப்ரீபெய்ட்/UPI கட்டணத்திற்கு மாற்ற விரும்புகிறீர்களா?"
            ),
            "TPL_DOOR_LOCKED", new LocalizedText(
                    "Hi! Looks like we missed you — the door was locked when we stopped by with your %s order (%s). Which day works best for us to visit again?",
                    "नमस्ते! हम %s का आपका ऑर्डर (%s) लेकर आए थे, पर तब दरवाज़ा बंद था। अगली बार किस दिन आना सुविधाजनक रहेगा?",
                    "Namaste! Hum %s ka aapka order (%s) lekar aaye the, par tab darwaza band tha. Agli baar kis din aana best rahega?",
                    "வணக்கம்! உங்கள் %s ஆர்டருடன் (%s) வந்தோம், அப்போது கதவு பூட்டியிருந்தது. மீண்டும் எந்த நாள் வருவது வசதியாக இருக்கும்?"
            ),
            "TPL_FUTURE_DELIVERY", new LocalizedText(
                    "Hi! Got your note to hold your %s order (%s) for later — happy to plan around you! Which day works best?",
                    "नमस्ते! हमने %s का आपका ऑर्डर (%s) बाद में डिलीवर करने की बात नोट कर ली है। आपके लिए कौन सा दिन ठीक रहेगा?",
                    "Namaste! Humne %s ka aapka order (%s) baad mein deliver karne ki baat note kar li hai. Aapke liye kaun sa din best rahega?",
                    "வணக்கம்! உங்கள் %s ஆர்டரை (%s) பிறகு வழங்கும் உங்கள் விருப்பத்தைக் குறித்தோம். உங்களுக்கு எந்த நாள் வசதியாக இருக்கும்?"
            ),
            "TPL_NOT_ORDERED_CHECK", new LocalizedText(
                    "Hi! Quick check on your %s order (%s) — it was flagged as not ordered. Would you like us to try delivering it again?",
                    "नमस्ते! %s के आपके ऑर्डर (%s) पर 'ऑर्डर नहीं किया' दर्ज हुआ है। क्या आप इसे दोबारा डिलीवर करवाना चाहेंगे?",
                    "Namaste! %s ke aapke order (%s) par 'not ordered' mark hua tha. Kya aap chahte hain ki hum iski delivery dobara try karein?",
                    "வணக்கம்! உங்கள் %s ஆர்டர் (%s) 'ஆர்டர் செய்யவில்லை' என குறிக்கப்பட்டுள்ளது. இதை மீண்டும் வழங்க முயற்சிக்கலாமா?"
            ),
            "TPL_REFUSAL_CONFIRM", new LocalizedText(
                    "Hi! We noticed your %s order (%s) wasn't picked up during delivery. Would you like us to give it another try?",
                    "नमस्ते! हमने देखा कि %s का आपका ऑर्डर (%s) डिलीवरी के समय लिया नहीं गया। क्या आप चाहेंगे कि हम एक बार फिर कोशिश करें?",
                    "Namaste! Humne dekha ki %s ka aapka order (%s) delivery ke time liya nahi gaya. Kya aap chahenge ki hum ek baar phir try karein?",
                    "வணக்கம்! உங்கள் %s ஆர்டர் (%s) டெலிவரி போது பெறப்படவில்லை. மீண்டும் ஒருமுறை முயற்சிக்க விரும்புகிறீர்களா?"
            ),
            "TPL_OTHER_REASON", new LocalizedText(
                    "Hi! There's an update needed for your %s order (%s). How would you like to proceed?",
                    "नमस्ते! %s के आपके ऑर्डर (%s) के लिए आपके जवाब की ज़रूरत है। आप आगे कैसे बढ़ना चाहेंगे?",
                    "Namaste! %s ke aapke order (%s) ke liye ek update chahiye. Aap aage kaise proceed karna chahenge?",
                    "வணக்கம்! உங்கள் %s ஆர்டர் (%s) குறித்து ஒரு தகவல் தேவை. அடுத்து எப்படித் தொடர விரும்புகிறீர்கள்?"
            )
    );

    private static final LocalizedText OPT_OUT_CLOSING = new LocalizedText(
            "All set! You won't get any more messages about this shipment.",
            "ठीक है! अब आपको इस शिपमेंट के बारे में कोई और संदेश नहीं मिलेगा।",
            "Done! Ab aapko is shipment ke liye koi aur message nahi aayega.",
            "சரி! இந்த பார்சலுக்கு இனி செய்திகள் அனுப்பப்படமாட்டாது."
    );

    private static final LocalizedText OPT_OUT_DISAMBIGUATION = new LocalizedText(
            "Just checking — would you like us to pause updates for this shipment (reply STOP)?",
            "बस एक पुष्टि — क्या आप इस शिपमेंट के अपडेट बंद करना चाहते हैं (STOP लिखें)?",
            "Bas confirm kar rahe hain — kya aap is shipment ke updates band karna chahte hain (STOP reply karein)?",
            "சிறு உறுதிப்படுத்தல் — இந்த பார்சலுக்கான செய்திகளை நிறுத்த விரும்புகிறீர்களா (STOP என பதிலளிக்கவும்)?"
    );

    private static final LocalizedText ESCALATION_CLOSING = new LocalizedText(
            "I've looped in our support team for you — they'll take a look and reach out soon.",
            "हमने आपकी बातचीत अपनी सपोर्ट टीम को भेज दी है — वे इसे देखकर जल्द आपसे संपर्क करेंगे।",
            "Humne aapki chat apni support team ko de di hai — ve dekhkar jald aapse connect karenge.",
            "உங்கள் உரையாடலை எங்கள் ஆதரவு குழுவிடம் பகிர்ந்துள்ளோம் — அவர்கள் பார்த்து விரைவில் தொடர்பு கொள்வார்கள்."
    );

    private static final LocalizedText SLA_REMINDER = new LocalizedText(
            "Friendly nudge: your %s order (%s) is still waiting on your reply. Let us know how you'd like to move forward!",
            "एक छोटा रिमाइंडर: %s से आपका ऑर्डर (%s) आपके जवाब का इंतज़ार कर रहा है। बताएं, हम आगे क्या करें?",
            "Chhota sa reminder: %s se aapka order (%s) aapke reply ka wait kar raha hai. Batayein, aage kaise proceed karein?",
            "சிறு நினைவூட்டல்: உங்கள் %s ஆர்டர் (%s) உங்கள் பதிலுக்காகக் காத்திருக்கிறது. அடுத்து என்ன செய்யலாம் என்று சொல்லுங்கள்!"
    );

    private static final LocalizedText UNSERVICEABLE_PINCODE = new LocalizedText(
            "We aren't delivering to pincode %s just yet — could you share another nearby pincode where we can reach you?",
            "पिनकोड %s पर अभी हमारी डिलीवरी उपलब्ध नहीं है — क्या आप पास का कोई दूसरा पिनकोड बता सकते हैं?",
            "Pincode %s par abhi hamari delivery nahi ho rahi hai — kya aap koi alternate pincode share kar sakte hain?",
            "பின்கோடு %s இல் தற்போது டெலிவரி இல்லை — அருகிலுள்ள வேறு ஒரு பின்கோடை பகிர முடியுமா?"
    );

    private static final LocalizedText CLARIFICATION_FALLBACK = new LocalizedText(
            "Let's get this sorted for you! Share a delivery date (today to +3 days, excluding Sundays) and slot (morning/afternoon/evening), or send your updated address with pincode.",
            "चलिए इसे आसान बनाते हैं! अपनी पसंदीदा डिलीवरी तारीख (आज से 3 दिन के भीतर, रविवार छोड़कर) और स्लॉट (morning/afternoon/evening) बताएं, या नया पता और पिनकोड भेजें।",
            "Chaliye ise easy banate hain! Apni preferred delivery date (aaj se +3 din, Sunday chhodkar) aur slot (morning/afternoon/evening) batayein, ya updated address aur pincode share karein.",
            "இதை எளிதாக முடிப்போம்! விருப்பமான தேதி (இன்று முதல் 3 நாட்களுக்குள், ஞாயிறு தவிர) மற்றும் நேரம் (morning/afternoon/evening), அல்லது புதிய முகவரி மற்றும் பின்கோடை பகிரவும்."
    );

    private static final LocalizedText PREPAID_WITH_LINK = new LocalizedText(
            "Confirmed! Shipment %s is now switched to prepaid. You can pay online here: %s",
            "हो गया! आपका शिपमेंट %s अब प्रीपेड मोड में है। यहाँ ऑनलाइन भुगतान करें: %s",
            "Ho gaya! Aapka shipment %s ab prepaid mode mein switch ho gaya hai. Yahan se online pay karein: %s",
            "முடிந்தது! உங்கள் பார்சல் %s இப்போது ப்ரீபெய்ட் முறைக்கு மாற்றப்பட்டது. ஆன்லைனில் செலுத்த: %s"
    );

    private static final LocalizedText PREPAID_PENDING_LINK = new LocalizedText(
            "Confirmed! Shipment %s is now switched to prepaid. Your payment link will arrive shortly.",
            "हो गया! आपका शिपमेंट %s अब प्रीपेड मोड में है। आपका पेमेंट लिंक जल्द ही पहुँच जाएगा।",
            "Ho gaya! Aapka shipment %s ab prepaid mode mein switch ho gaya hai. Aapka payment link jald hi aa jayega.",
            "முடிந்தது! உங்கள் பார்சல் %s இப்போது ப்ரீபெய்ட் முறைக்கு மாற்றப்பட்டது. உங்கள் கட்டண இணைப்பு விரைவில் வரும்."
    );

    public String starterTemplateKey(String reasonCode, String courierRemark) {
        NdrReasonCode rc = NdrReasonCode.fromRaw(reasonCode);
        String rem = courierRemark == null ? "" : courierRemark.toLowerCase(Locale.ROOT);
        return switch (rc) {
            case ADDRESS_ISSUE -> {
                if (rem.contains("landmark")) yield "TPL_ADDRESS_LANDMARK";
                if (rem.contains("incomplete") || rem.contains("missing") || rem.contains("house") || rem.contains("flat")) {
                    yield "TPL_ADDRESS_INCOMPLETE";
                }
                yield "TPL_ADDRESS_PINCODE";
            }
            case COD_NOT_READY ->
                    rem.contains("upi") || rem.contains("online") ? "TPL_COD_PREPAID_SWITCH" : "TPL_COD_CASH_REATTEMPT";
            case CUSTOMER_NOT_REACHABLE ->
                    rem.contains("locked") ? "TPL_DOOR_LOCKED" : "TPL_CUSTOMER_UNAVAILABLE";
            case FUTURE_DELIVERY_REQUESTED -> "TPL_FUTURE_DELIVERY";
            case CUSTOMER_REFUSED ->
                    rem.contains("not ordered") ? "TPL_NOT_ORDERED_CHECK" : "TPL_REFUSAL_CONFIRM";
            case OTHERS_REASON -> "TPL_OTHER_REASON";
        };
    }

    public String renderStarter(String templateKey, String brandName, String awb, String language) {
        String key = templateKey == null ? "" : templateKey.trim();
        LocalizedText template = STARTERS.getOrDefault(key, DEFAULT_STARTER);
        String body = template.format(language, safeBrand(brandName), safeAwb(awb));
        return body + "\n\n" + stopFooter(language);
    }

    public String stopFooter(String language) {
        return STOP_FOOTER.get(language);
    }

    public String optOutClosing(String language) {
        return OPT_OUT_CLOSING.get(language);
    }

    public String optOutDisambiguation(String language) {
        return OPT_OUT_DISAMBIGUATION.get(language);
    }

    public String escalationClosing(String language) {
        return ESCALATION_CLOSING.get(language);
    }

    public String slaReminder(String brandName, String awb, String language) {
        String body = SLA_REMINDER.format(language, safeBrand(brandName), safeAwb(awb));
        return body + "\n\n" + stopFooter(language);
    }

    public String nonTextReply() {
        return NON_TEXT_REPLY;
    }

    public String unserviceablePincode(String pincode, String language) {
        String safePin = (pincode == null || pincode.isBlank()) ? "given" : pincode.trim();
        return UNSERVICEABLE_PINCODE.format(language, safePin);
    }

    public String clarificationFallback(String language) {
        return CLARIFICATION_FALLBACK.get(language);
    }

    public String prepaidConfirmedWithLink(String awb, String paymentUrl, String language) {
        return PREPAID_WITH_LINK.format(language, safeAwb(awb), paymentUrl);
    }

    public String prepaidConfirmedPendingLink(String awb, String language) {
        return PREPAID_PENDING_LINK.format(language, safeAwb(awb));
    }

    private String safeBrand(String brandName) {
        return (brandName == null || brandName.isBlank()) ? DEFAULT_BRAND : brandName.trim();
    }

    private String safeAwb(String awb) {
        return (awb == null || awb.isBlank()) ? DEFAULT_AWB : awb.trim();
    }
}
