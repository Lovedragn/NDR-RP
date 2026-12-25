package com.dellivery.ndr.safety;

import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * 8 deterministic starter/closing templates (reason_code x courier_remark) plus localized
 * opt-out footers, text-only gate reply, SLA reminder, and escalation/closing notices.
 */
@Service
public class TemplateCatalogService {

    public static final String NON_TEXT_REPLY = "Please reply in text";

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
            case "CUSTOMER_UNAVAILABLE", "DOOR_LOCKED", "NO_ANSWER" ->
                    rem.contains("locked") ? "TPL_DOOR_LOCKED" : "TPL_CUSTOMER_UNAVAILABLE";
            case "FUTURE_DELIVERY_REQUESTED" -> "TPL_FUTURE_DELIVERY";
            case "NOT_ORDERED", "FAKE_ORDER" -> "TPL_NOT_ORDERED_CHECK";
            case "CUSTOMER_REFUSED", "REFUSED" -> "TPL_REFUSAL_CONFIRM";
            default -> "TPL_CUSTOMER_UNAVAILABLE";
        };
    }

    public String renderStarter(String templateKey, String brandName, String awb, String language) {
        String body = switch (templateKey) {
            case "TPL_ADDRESS_LANDMARK", "TPL_ADDRESS_PINCODE" -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपका शिपमेंट (%s) पते की समस्या के कारण डिलीवर नहीं हो सका। कृपया सही पता और पिनकोड साझा करें ताकि हम दोबारा प्रयास कर सकें।", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் பார்சல் (%s) முகவரி சிக்கல் காரணமாக வழங்க முடியவில்லை. மறுமுயற்சிக்கு சரியான முகவரி மற்றும் பின்கோடை பகிரவும்.", brandName, awb);
                case "hinglish" -> String.format("Namaste! %s se aapka shipment (%s) address issue ki wajah se deliver nahi ho saka. Kripya sahi address aur pincode share karein.", brandName, awb);
                default -> String.format("Hi! Your %s shipment (%s) could not be delivered due to an address issue. Please share your updated address and 6-digit pincode so we can check serviceability and reattempt.", brandName, awb);
            };
            case "TPL_ADDRESS_INCOMPLETE" -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपका शिपमेंट (%s) अधूरे पते के कारण डिलीवर नहीं हो सका। कृपया पूरा घर/फ्लैट नंबर, लैंडमार्क और 6-अंकों का पिनकोड साझा करें।", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் பார்சல் (%s) முழுமையற்ற முகவரி காரணமாக வழங்க முடியவில்லை. முழு வீடு/பிளாட் எண், அடையாளம் மற்றும் 6 இலக்க பின்கோடை பகிரவும்.", brandName, awb);
                case "hinglish" -> String.format("Namaste! %s se aapka shipment (%s) incomplete address ki wajah se deliver nahi ho saka. Kripya poora house/flat number, landmark aur 6-digit pincode share karein.", brandName, awb);
                default -> String.format("Hi! Your %s shipment (%s) could not be delivered because the address is incomplete. Please share your full house/flat number, landmark, and 6-digit pincode so we can reattempt.", brandName, awb);
            };
            case "TPL_COD_PREPAID_SWITCH", "TPL_COD_CASH_REATTEMPT" -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपका COD शिपमेंट (%s) डिलीवर नहीं हो सका क्योंकि नकद राशि उपलब्ध नहीं थी। क्या आप prepaid पर स्विच करना चाहेंगे या नया डिलीवरी समय चुनना चाहेंगे?", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் COD பார்சல் (%s) ரொக்கம் தயாராக இல்லாததால் வழங்க முடியவில்லை. prepaid ஆக மாற்ற விரும்புகிறீர்களா அல்லது புதிய தேதி/நேரம் வேண்டுமா?", brandName, awb);
                case "hinglish" -> String.format("Namaste! %s se aapka COD shipment (%s) cash ready na hone ki wajah se deliver nahi hua. Kya aap prepaid switch karna chahenge ya reattempt date/slot batayenge?", brandName, awb);
                default -> String.format("Hi! Your %s COD shipment (%s) could not be delivered because cash was not ready. Would you like to switch to prepaid or schedule a reattempt (morning/afternoon/evening)?", brandName, awb);
            };
            case "TPL_DOOR_LOCKED" -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपका शिपमेंट (%s) डिलीवर करने गए थे लेकिन दरवाज़ा बंद था। कृपया अपनी पसंदीदा तारीख और स्लॉट (morning/afternoon/evening) बताएं।", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் பார்சல் (%s) வழங்க முயன்றபோது கதவு பூட்டப்பட்டிருந்தது. விருப்பமான தேதி மற்றும் நேரத்தை (morning/afternoon/evening) தெரிவிக்கவும்.", brandName, awb);
                case "hinglish" -> String.format("Namaste! Hamare courier ne %s se aapka shipment (%s) deliver karne ki koshish ki par darwaza band tha. Kripya preferred IST date (today to +3 days, no Sundays) aur slot (morning/afternoon/evening) batayein.", brandName, awb);
                default -> String.format("Hi! Our courier tried delivering your %s shipment (%s) but the door was locked. Please share a preferred IST date (today to +3 days, no Sundays) and slot (morning/afternoon/evening).", brandName, awb);
            };
            case "TPL_FUTURE_DELIVERY" -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपके शिपमेंट (%s) के लिए भविष्य की डिलीवरी का अनुरोध मिला है। कृपया अपनी पसंदीदा IST तारीख (आज से +3 दिन, रविवार छोड़कर) और स्लॉट (morning/afternoon/evening) बताएं।", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் பார்சலுக்கு (%s) எதிர்கால டெலிவரி கோரிக்கை பெறப்பட்டது. விருப்பமான IST தேதி (இன்றிலிருந்து +3 நாட்கள், ஞாயிறு தவிர) மற்றும் நேரத்தை (morning/afternoon/evening) தெரிவிக்கவும்.", brandName, awb);
                case "hinglish" -> String.format("Namaste! %s se aapke shipment (%s) ke liye future delivery request mili hai. Kripya apni preferred IST date (today to +3 days, no Sundays) aur slot (morning/afternoon/evening) batayein.", brandName, awb);
                default -> String.format("Hi! We noted a future delivery request for your %s shipment (%s). Please reply with your preferred IST date (today to +3 days, excluding Sundays) and slot (morning/afternoon/evening).", brandName, awb);
            };
            case "TPL_NOT_ORDERED_CHECK" -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपका शिपमेंट (%s) डिलीवर नहीं हो सका। क्या परिवार के किसी सदस्य ने इसे ऑर्डर किया था? यदि नहीं, तो हम इसे पुष्टि के बाद वापस भेज सकते हैं।", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் பார்சல் (%s) வழங்க முடியவில்லை. குடும்ப உறுப்பினர் யாராவது ஆர்டர் செய்தார்களா? இல்லையெனில் உறுதிப்படுத்திய பின் திருப்பி அனுப்பலாம்.", brandName, awb);
                case "hinglish" -> String.format("Namaste! %s se aapka shipment (%s) 'not ordered' mark hua tha. Kya family mein kisi ne order kiya tha? Agar nahi, toh hum confirm karne ke baad return (RTO) kar sakte hain.", brandName, awb);
                default -> String.format("Hi! Your %s shipment (%s) could not be delivered as marked 'not ordered'. Did a family member order it? If not, we can confirm before returning it.", brandName, awb);
            };
            case "TPL_REFUSAL_CONFIRM" -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपका शिपमेंट (%s) अस्वीकार किया गया था। क्या आप इसे दोबारा डिलीवर करवाना चाहते हैं या पुष्टि करके RTO (वापस) करवाना चाहते हैं?", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் பார்சல் (%s) நிராகரிக்கப்பட்டது. மறுமுயற்சி வேண்டுமா அல்லது உறுதிப்படுத்தி RTO செய்யலாமா?", brandName, awb);
                case "hinglish" -> String.format("Namaste! %s se aapka shipment (%s) refused mark hua tha. Kya aap reattempt schedule karna chahte hain ya confirm karke RTO (return) karwana chahte hain?", brandName, awb);
                default -> String.format("Hi! Your %s shipment (%s) was marked refused. Would you like to schedule a reattempt, or confirm returning it to origin (RTO)?", brandName, awb);
            };
            default -> switch (language) {
                case "hi" -> String.format("नमस्ते! %s से आपका शिपमेंट (%s) डिलीवर नहीं हो सका। कृपया दोबारा डिलीवरी के लिए अपनी पसंदीदा तारीख और स्लॉट (morning/afternoon/evening) बताएं।", brandName, awb);
                case "ta" -> String.format("வணக்கம்! %s இலிருந்து உங்கள் பார்சல் (%s) வழங்க முடியவில்லை. மறுமுயற்சிக்கு விருப்பமான தேதி மற்றும் நேரத்தை (morning/afternoon/evening) தெரிவிக்கவும்.", brandName, awb);
                case "hinglish" -> String.format("Namaste! %s se aapka shipment (%s) deliver nahi ho saka. Kripya reattempt ke liye date aur slot (morning/afternoon/evening) batayein.", brandName, awb);
                default -> String.format("Hi! Your %s shipment (%s) could not be delivered. Please reply with your preferred IST date (today to +3 days, excluding Sundays) and slot (morning/afternoon/evening).", brandName, awb);
            };
        };
        return body + "\n\n" + stopFooter(language);
    }

    public String stopFooter(String language) {
        return switch (language) {
            case "hi" -> "संदेश बंद करने के लिए STOP लिखकर भेजें।";
            case "ta" -> "செய்திகளை நிறுத்த STOP என பதிலளிக்கவும்.";
            case "hinglish" -> "Messages band karne ke liye STOP reply karein.";
            default -> "Reply STOP to stop messages";
        };
    }

    public String optOutClosing(String language) {
        return switch (language) {
            case "hi" -> "आपकी पसंद का सम्मान करते हैं। अब आपको इस शिपमेंट के बारे में कोई संदेश नहीं भेजा जाएगा।";
            case "ta" -> "உங்கள் விருப்பத்திற்கு மதிப்பளிக்கிறோம். இந்த பார்சலுக்கு இனி செய்திகள் அனுப்பப்படமாட்டாது.";
            case "hinglish" -> "Aapki request save kar li gayi hai. Ab aapko is shipment ke liye koi message nahi aayega.";
            default -> "Understood. You have been opted out and will not receive further messages for this shipment.";
        };
    }

    public String optOutDisambiguation(String language) {
        return switch (language) {
            case "hi" -> "क्या आप संदेश बंद करना चाहते हैं (STOP) या इस ऑर्डर को रद्द/वापस करना चाहते हैं?";
            case "ta" -> "செய்திகளை நிறுத்த விரும்புகிறீர்களா (STOP) அல்லது இந்த பார்சலை ரத்து செய்ய விரும்புகிறீர்களா?";
            case "hinglish" -> "Confirm karne ke liye — kya aap messages band karna chahte hain (STOP reply karein), ya is shipment ko cancel/reschedule karwana chahte hain?";
            default -> "Just to confirm — would you like us to stop sending messages (reply STOP), or do you want help canceling/rescheduling this shipment?";
        };
    }

    public String escalationClosing(String language) {
        return switch (language) {
            case "hi" -> "समझते हैं। हम आपकी बातचीत को हमारे सपोर्ट विशेषज्ञ को सौंप रहे हैं। वे जल्द ही संपर्क करेंगे।";
            case "ta" -> "புரிகிறது. உங்கள் உரையாடலை எங்கள் ஆதரவு குழுவிற்கு மாற்றுகிறோம். விரைவில் தொடர்பு கொள்வார்கள்.";
            case "hinglish" -> "Samajh gaye. Hum aapki chat apni support team ko escalate kar rahe hain. Ve jald hi aapse sampark karenge.";
            default -> "Understood. I am escalating this conversation to our support team for personal assistance. Thank you for your patience.";
        };
    }

    public String slaReminder(String brandName, String awb, String language) {
        String body = switch (language) {
            case "hi" -> String.format("याद दिलाने के लिए संदेश: %s से आपका शिपमेंट (%s) आपकी प्रतिक्रिया का इंतज़ार कर रहा है। कृपया दोबारा डिलीवरी या पते के लिए जवाब दें।", brandName, awb);
            case "ta" -> String.format("நினைவூட்டல்: %s இலிருந்து உங்கள் பார்சல் (%s) உங்கள் பதிலுக்காக காத்திருக்கிறது. மறுமுயற்சிக்கு பதிலளிக்கவும்.", brandName, awb);
            case "hinglish" -> String.format("Friendly reminder: %s se aapka shipment (%s) return (RTO) se bachane ke liye aapke reply ka wait kar raha hai. Kripya preferred delivery slot ya updated address batayein.", brandName, awb);
            default -> String.format("Friendly reminder: your %s shipment (%s) is awaiting your confirmation to avoid return to origin. Reply with your preferred delivery slot or updated address.", brandName, awb);
        };
        return body + "\n\n" + stopFooter(language);
    }

    public String nonTextReply() {
        return NON_TEXT_REPLY;
    }

    public String unserviceablePincode(String pincode, String language) {
        return switch (language) {
            case "hi" -> String.format("क्षमा करें, पिनकोड %s अभी डिलीवरी के लिए उपलब्ध नहीं है। कृपया कोई अन्य सेवा योग्य पिनकोड साझा करें।", pincode);
            case "ta" -> String.format("மன்னிக்கவும், பின்கோடு %s தற்போது சேவையில் இல்லை. தயவுசெய்து வேறு சேவைக்குரிய பின்கோடை பகிரவும்.", pincode);
            case "hinglish" -> String.format("Maaf kijiye, pincode %s abhi delivery ke liye unserviceable hai. Kripya koi alternate serviceable pincode aur landmark share karein.", pincode);
            default -> String.format("Sorry, pincode %s is currently unserviceable for delivery. Could you please share an alternate serviceable pincode and landmark?", pincode);
        };
    }
}
