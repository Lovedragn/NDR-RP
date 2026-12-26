package com.dellivery.ndr.safety;

import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * Deterministic starter, reminder, and safety-gate templates across English, Hindi, Tamil,
 * and Hinglish. Each starter asks one primary question with neutral, promise-free copy and
 * appends a localized STOP opt-out footer.
 */
@Service
public class TemplateCatalogService {

    public static final String NON_TEXT_REPLY = "Please reply in text";

    private static final String DEFAULT_BRAND = "your";
    private static final String DEFAULT_AWB = "N/A";

    public String starterTemplateKey(String reasonCode, String courierRemark) {
        String rc = (reasonCode == null ? "GENERAL" : reasonCode.trim().toUpperCase(Locale.ROOT));
        String rem = (courierRemark == null ? "" : courierRemark.toLowerCase(Locale.ROOT));
        return switch (rc) {
            case "ADDRESS_ISSUE", "INCORRECT_ADDRESS", "WRONG_ADDRESS" -> {
                if (rem.contains("landmark")) yield "TPL_ADDRESS_LANDMARK";
                if (rem.contains("incomplete") || rem.contains("missing") || rem.contains("house") || rem.contains("flat")) {
                    yield "TPL_ADDRESS_INCOMPLETE";
                }
                yield "TPL_ADDRESS_PINCODE";
            }
            case "COD_NOT_READY", "CASH_NOT_READY" ->
                    rem.contains("upi") || rem.contains("online") ? "TPL_COD_PREPAID_SWITCH" : "TPL_COD_CASH_REATTEMPT";
            case "DOOR_LOCKED" -> "TPL_DOOR_LOCKED";
            case "CUSTOMER_UNAVAILABLE", "NO_ANSWER" ->
                    rem.contains("locked") ? "TPL_DOOR_LOCKED" : "TPL_CUSTOMER_UNAVAILABLE";
            case "FUTURE_DELIVERY_REQUESTED" -> "TPL_FUTURE_DELIVERY";
            case "NOT_ORDERED", "FAKE_ORDER" -> "TPL_NOT_ORDERED_CHECK";
            case "CUSTOMER_REFUSED", "REFUSED" -> "TPL_REFUSAL_CONFIRM";
            default -> "TPL_CUSTOMER_UNAVAILABLE";
        };
    }

    public String renderStarter(String templateKey, String brandName, String awb, String language) {
        String key = (templateKey == null ? "" : templateKey.trim());
        String lang = normalizeLanguage(language);
        String brand = safeBrand(brandName);
        String orderId = safeAwb(awb);
        String body = switch (key) {
            case "TPL_ADDRESS_LANDMARK" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! हम %s का आपका ऑर्डर (%s) डिलीवर नहीं कर पाए क्योंकि लोकेशन नहीं मिल पाई। क्या आप पास का कोई लैंडमार्क बता सकते हैं?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டரை (%s) வழங்க முடியவில்லை, இடம் தெளிவாக இல்லை. அருகிலுள்ள ஒரு அடையாளத்தை (கோவில்/கடை) பகிர முடியுமா?", brand, orderId);
                case "hinglish" -> String.format("Namaste! Hum %s ka aapka order (%s) deliver nahi kar paaye kyunki location nahi mil paayi. Kya aap paas ka koi landmark share kar sakte hain?", brand, orderId);
                default -> String.format("Hi! We couldn't locate the address for your %s order (%s). Could you share a nearby landmark to help our delivery team?", brand, orderId);
            };
            case "TPL_ADDRESS_PINCODE" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! आपके %s ऑर्डर (%s) के पिनकोड का मिलान नहीं हो पाया। क्या आप अपना सही 6-अंकों का पिनकोड बता सकते हैं?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டரின் (%s) பின்கோடு பொருந்தவில்லை. சரியான 6 இலக்க பின்கோடை பகிர முடியுமா?", brand, orderId);
                case "hinglish" -> String.format("Namaste! Aapke %s order (%s) ka pincode match nahi ho paaya. Kya aap apna sahi 6-digit pincode bata sakte hain?", brand, orderId);
                default -> String.format("Hi! We couldn't match the pincode for your %s order (%s). Could you share the correct 6-digit pincode?", brand, orderId);
            };
            case "TPL_ADDRESS_INCOMPLETE" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! आपका %s ऑर्डर (%s) डिलीवर करने के लिए पते की कुछ जानकारी अधूरी है। क्या आप घर/फ्लैट नंबर और बिल्डिंग या गली का नाम बता सकते हैं?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டரை (%s) வழங்க முகவரியில் சில விவரங்கள் இல்லை. வீடு/பிளாட் எண் மற்றும் தெரு பெயரை பகிர முடியுமா?", brand, orderId);
                case "hinglish" -> String.format("Namaste! Aapka %s order (%s) deliver karne ke liye address details adhuri hain. Kya aap house/flat number aur building ya street name share kar sakte hain?", brand, orderId);
                default -> String.format("Hi! We're missing a few address details for your %s order (%s). Could you share your house/flat number and street or building name?", brand, orderId);
            };
            case "TPL_COD_PREPAID_SWITCH" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! %s से आपका COD ऑर्डर (%s) आज पूरा नहीं हो पाया। क्या आप इसे ऑनलाइन/UPI पेमेंट में बदलना चाहेंगे?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s COD ஆர்டர் (%s) இன்று வழங்க முடியவில்லை. ஆன்லைன்/UPI கட்டணத்திற்கு மாற்ற விரும்புகிறீர்களா?", brand, orderId);
                case "hinglish" -> String.format("Namaste! %s ka aapka COD order (%s) aaj complete nahi ho paaya. Kya aap ise online/UPI (prepaid) mein switch karna chahenge?", brand, orderId);
                default -> String.format("Hi! Delivery of your %s COD order (%s) couldn't be completed today. Would you like to switch to prepaid/UPI payment?", brand, orderId);
            };
            case "TPL_COD_CASH_REATTEMPT" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! %s से आपका COD ऑर्डर (%s) आज डिलीवर नहीं हो पाया। दोबारा कोशिश के लिए कौन सा दिन ठीक रहेगा?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s COD ஆர்டரை (%s) இன்று வழங்க முடியவில்லை. மறுமுயற்சிக்கு எந்த நாள் வசதியாக இருக்கும்?", brand, orderId);
                case "hinglish" -> String.format("Namaste! %s ka aapka COD order (%s) aaj deliver nahi ho paaya. Dobara try karne ke liye kaun sa din theek rahega?", brand, orderId);
                default -> String.format("Hi! Delivery of your %s COD order (%s) couldn't be completed today. Which day works best for another attempt?", brand, orderId);
            };
            case "TPL_DOOR_LOCKED" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! हम %s का आपका ऑर्डर (%s) लेकर आए थे, पर दरवाज़ा बंद मिला। दोबारा कोशिश के लिए कौन सा दिन सुविधाजनक रहेगा?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டருடன் (%s) வந்தோம், ஆனால் கதவு பூட்டப்பட்டிருந்தது. மறுமுயற்சிக்கு எந்த நாள் வசதியாக இருக்கும்?", brand, orderId);
                case "hinglish" -> String.format("Namaste! Hum %s ka aapka order (%s) lekar aaye the, par darwaza band mila. Dobara try karne ke liye kaun sa din theek rahega?", brand, orderId);
                default -> String.format("Hi! We couldn't deliver your %s order (%s) as the door was locked. Which day works best for another attempt?", brand, orderId);
            };
            case "TPL_FUTURE_DELIVERY" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! हमने %s के आपके ऑर्डर (%s) को बाद में डिलीवर करने का अनुरोध नोट कर लिया है। आपके लिए कौन सा दिन ठीक रहेगा?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டரை (%s) பிறகு வழங்கும் கோரிக்கையை குறித்தோம். உங்களுக்கு எந்த நாள் வசதியாக இருக்கும்?", brand, orderId);
                case "hinglish" -> String.format("Namaste! Humne %s ke aapke order (%s) ko baad mein deliver karne ki request note kar li hai. Aapke liye kaun sa din theek rahega?", brand, orderId);
                default -> String.format("Hi! We've noted your request to reschedule your %s order (%s). Which day works best for you?", brand, orderId);
            };
            case "TPL_NOT_ORDERED_CHECK" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! %s से आपका ऑर्डर (%s) 'ऑर्डर नहीं किया' के रूप में दर्ज हुआ है। क्या आप इसे दोबारा डिलीवर करवाना चाहते हैं?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டர் (%s) 'ஆர்டர் செய்யவில்லை' என குறிக்கப்பட்டுள்ளது. இதை மீண்டும் வழங்க முயற்சிக்கலாமா?", brand, orderId);
                case "hinglish" -> String.format("Namaste! %s ka aapka order (%s) 'not ordered' mark hua tha. Kya aap chahte hain ki hum iski delivery dobara try karein?", brand, orderId);
                default -> String.format("Hi! Your %s order (%s) was marked as not ordered. Would you like us to try delivering it again?", brand, orderId);
            };
            case "TPL_REFUSAL_CONFIRM" -> switch (lang) {
                case "hi" -> String.format("नमस्ते! %s से आपका ऑर्डर (%s) डिलीवरी पर स्वीकार नहीं हो पाया। क्या आप चाहते हैं कि हम दोबारा कोशिश करें?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டர் (%s) டெலிவரி போது பெறப்படவில்லை. மீண்டும் முயற்சிக்க விரும்புகிறீர்களா?", brand, orderId);
                case "hinglish" -> String.format("Namaste! %s ka aapka order (%s) delivery par accept nahi ho paaya. Kya aap chahte hain ki hum dobara try karein?", brand, orderId);
                default -> String.format("Hi! Your %s order (%s) wasn't accepted during delivery. Would you like us to try again?", brand, orderId);
            };
            default -> switch (lang) {
                case "hi" -> String.format("नमस्ते! %s से आपका ऑर्डर (%s) आज डिलीवर नहीं हो पाया। दोबारा कोशिश के लिए कौन सा दिन और स्लॉट (morning/afternoon/evening) ठीक रहेगा?", brand, orderId);
                case "ta" -> String.format("வணக்கம்! உங்கள் %s ஆர்டரை (%s) இன்று வழங்க முடியவில்லை. மறுமுயற்சிக்கு எந்த நாள் மற்றும் நேரம் (morning/afternoon/evening) வசதியாக இருக்கும்?", brand, orderId);
                case "hinglish" -> String.format("Namaste! %s ka aapka order (%s) aaj deliver nahi ho paaya. Dobara try karne ke liye kaun sa din aur slot (morning/afternoon/evening) theek rahega?", brand, orderId);
                default -> String.format("Hi! We couldn't deliver your %s order (%s) today. Which day and preferred slot (morning, afternoon, or evening) works best for another attempt?", brand, orderId);
            };
        };
        return body + "\n\n" + stopFooter(lang);
    }

    public String stopFooter(String language) {
        return switch (normalizeLanguage(language)) {
            case "hi" -> "संदेश बंद करने के लिए STOP लिखकर भेजें।";
            case "ta" -> "செய்திகளை நிறுத்த STOP என பதிலளிக்கவும்.";
            case "hinglish" -> "Messages band karne ke liye STOP reply karein.";
            default -> "Reply STOP to stop messages.";
        };
    }

    public String optOutClosing(String language) {
        return switch (normalizeLanguage(language)) {
            case "hi" -> "समझ गए। अब आपको इस शिपमेंट के बारे में कोई संदेश नहीं भेजा जाएगा।";
            case "ta" -> "புரிந்தது. இந்த பார்சலுக்கு இனி செய்திகள் அனுப்பப்படமாட்டாது.";
            case "hinglish" -> "Samajh gaye. Ab aapko is shipment ke liye koi message nahi aayega.";
            default -> "Understood. You will not receive further messages for this shipment.";
        };
    }

    public String optOutDisambiguation(String language) {
        return switch (normalizeLanguage(language)) {
            case "hi" -> "पुष्टि के लिए — क्या आप केवल संदेश बंद करना चाहते हैं (STOP लिखें)?";
            case "ta" -> "உறுதிப்படுத்த — செய்திகளை மட்டும் நிறுத்த விரும்புகிறீர்களா (STOP என பதிலளிக்கவும்)?";
            case "hinglish" -> "Confirm karne ke liye — kya aap sirf messages band karna chahte hain (STOP reply karein)?";
            default -> "Just to confirm — would you like us to stop sending messages (reply STOP)?";
        };
    }

    public String escalationClosing(String language) {
        return switch (normalizeLanguage(language)) {
            case "hi" -> "हम आपकी बातचीत अपनी सपोर्ट टीम को सौंप रहे हैं। वे इसे देखकर आपसे संपर्क करेंगे।";
            case "ta" -> "உங்கள் உரையாடலை எங்கள் ஆதரவு குழுவிற்கு மாற்றுகிறோம். அவர்கள் சரிபார்த்து தொடர்பு கொள்வார்கள்.";
            case "hinglish" -> "Hum aapki chat apni support team ko forward kar rahe hain. Ve review karke aapse sampark karenge.";
            default -> "I'm passing this conversation to our support team. They will review it and follow up with you.";
        };
    }

    public String slaReminder(String brandName, String awb, String language) {
        String lang = normalizeLanguage(language);
        String brand = safeBrand(brandName);
        String orderId = safeAwb(awb);
        String body = switch (lang) {
            case "hi" -> String.format("याद दिलाने के लिए संदेश: %s से आपका ऑर्डर (%s) आपके जवाब का इंतज़ार कर रहा है। आप इसे आगे कैसे बढ़ाना चाहेंगे?", brand, orderId);
            case "ta" -> String.format("நினைவூட்டல்: உங்கள் %s ஆர்டர் (%s) உங்கள் பதிலுக்காக காத்திருக்கிறது. இதை எவ்வாறு தொடர விரும்புகிறீர்கள்?", brand, orderId);
            case "hinglish" -> String.format("Reminder: %s se aapka order (%s) aapke reply ka wait kar raha hai. Aap ise kaise proceed karwana chahenge?", brand, orderId);
            default -> String.format("Reminder: your %s order (%s) is still waiting for your reply. How would you like to proceed?", brand, orderId);
        };
        return body + "\n\n" + stopFooter(lang);
    }

    public String nonTextReply() {
        return NON_TEXT_REPLY;
    }

    public String unserviceablePincode(String pincode, String language) {
        String safePin = (pincode == null || pincode.isBlank()) ? "given" : pincode.trim();
        return switch (normalizeLanguage(language)) {
            case "hi" -> String.format("माफ़ करें, पिनकोड %s अभी डिलीवरी के लिए उपलब्ध नहीं है। क्या आप कोई दूसरा पिनकोड साझा कर सकते हैं?", safePin);
            case "ta" -> String.format("மன்னிக்கவும், பின்கோடு %s தற்போது சேவையில் இல்லை. வேறு ஒரு பின்கோடை பகிர முடியுமா?", safePin);
            case "hinglish" -> String.format("Maaf kijiye, pincode %s abhi delivery ke liye serviceable nahi hai. Kya aap koi alternate pincode share kar sakte hain?", safePin);
            default -> String.format("Sorry, pincode %s isn't serviceable for delivery right now. Could you share an alternate pincode?", safePin);
        };
    }

    public String clarificationFallback(String language) {
        return switch (normalizeLanguage(language)) {
            case "hi" -> "धन्यवाद! कृपया अपनी पसंदीदा डिलीवरी तारीख (आज से 3 दिन के भीतर, रविवार को छोड़कर) और स्लॉट (morning/afternoon/evening) बताएं, या अपना अपडेट किया हुआ पता और पिनकोड साझा करें।";
            case "ta" -> "நன்றி! தயவுசெய்து விருப்பமான தேதி (இன்று முதல் 3 நாட்களுக்குள், ஞாயிறு தவிர) மற்றும் நேரம் (morning/afternoon/evening), அல்லது புதிய முகவரி மற்றும் பின்கோடை பகிரவும்.";
            case "hinglish" -> "Shukriya! Kripya apni preferred delivery date (aaj se +3 din, Sunday chhodkar) aur slot (morning/afternoon/evening) batayein, ya updated address aur pincode share karein.";
            default -> "Thank you! Please share your preferred IST delivery date (today through +3 days, excluding Sundays) and slot (morning/afternoon/evening), or submit your updated address with pincode.";
        };
    }

    public String prepaidConfirmedWithLink(String awb, String paymentUrl, String language) {
        String orderId = safeAwb(awb);
        return switch (normalizeLanguage(language)) {
            case "hi" -> String.format("पुष्टि हो गई! आपका शिपमेंट %s प्रीपेड मोड में बदल दिया गया है। ऑनलाइन भुगतान करने के लिए यहाँ क्लिक करें: %s", orderId, paymentUrl);
            case "ta" -> String.format("உறுதிப்படுத்தப்பட்டது! உங்கள் பார்சல் %s ப்ரீபெய்ட் முறைக்கு மாற்றப்பட்டது. ஆன்லைனில் செலுத்த: %s", orderId, paymentUrl);
            case "hinglish" -> String.format("Confirmed! Aapka shipment %s prepaid mode mein switch ho gaya hai. Online payment complete karne ke liye yeh link use karein: %s", orderId, paymentUrl);
            default -> String.format("Confirmed! Shipment %s has been switched to prepaid payment mode. Complete your payment here: %s", orderId, paymentUrl);
        };
    }

    public String prepaidConfirmedPendingLink(String awb, String language) {
        String orderId = safeAwb(awb);
        return switch (normalizeLanguage(language)) {
            case "hi" -> String.format("पुष्टि हो गई! आपका शिपमेंट %s प्रीपेड मोड में बदल दिया गया है। आपका ऑनलाइन भुगतान लिंक शीघ्र ही भेजा जाएगा।", orderId);
            case "ta" -> String.format("உறுதிப்படுத்தப்பட்டது! உங்கள் பார்சல் %s ப்ரீபெய்ட் முறைக்கு மாற்றப்பட்டது. உங்கள் ஆன்லைன் கட்டண இணைப்பு விரைவில் அனுப்பப்படும்.", orderId);
            case "hinglish" -> String.format("Confirmed! Aapka shipment %s prepaid mode mein switch ho gaya hai. Aapka payment link jald hi share kiya jayega.", orderId);
            default -> String.format("Confirmed! Shipment %s has been switched to prepaid payment mode. Your payment link will follow shortly.", orderId);
        };
    }

    private String normalizeLanguage(String language) {
        if (language == null || language.isBlank()) {
            return "en";
        }
        String norm = language.trim().toLowerCase(Locale.ROOT);
        if (norm.equals("hinglish")) {
            return "hinglish";
        }
        if (norm.startsWith("hi")) {
            return "hi";
        }
        if (norm.startsWith("ta")) {
            return "ta";
        }
        return "en";
    }

    private String safeBrand(String brandName) {
        return (brandName == null || brandName.isBlank()) ? DEFAULT_BRAND : brandName.trim();
    }

    private String safeAwb(String awb) {
        return (awb == null || awb.isBlank()) ? DEFAULT_AWB : awb.trim();
    }
}
