package com.dellivery.ndr.ai;

public final class DecisionModels {

    private DecisionModels() {}

    public enum Intent {
        OPT_OUT_REQUEST,
        REFUSE_DELIVERY,
        ABUSIVE_OR_ANGRY,
        REQUEST_HUMAN,
        NOT_ORDERED,
        CONFIRM_YES,
        CONFIRM_NO,
        PREPAID_SWITCH,
        ADDRESS_UPDATE,
        REATTEMPT,
        UNKNOWN
    }

    public record DecisionResult(
            Intent intent,
            double confidence,
            double optOutProbability,
            double refusalProbability,
            double escalationProbability,
            double generativeReplyProbability,
            double replyRequiredProbability,
            boolean fallbackMode,
            int sharedInputTokens,
            int questionTokens,
            String replyLanguage
    ) {
        public DecisionResult(
                Intent intent,
                double confidence,
                double optOutProbability,
                double refusalProbability,
                double escalationProbability,
                double generativeReplyProbability,
                boolean fallbackMode,
                int sharedInputTokens,
                int questionTokens,
                String replyLanguage
        ) {
            this(intent, confidence, optOutProbability, refusalProbability, escalationProbability,
                    generativeReplyProbability, 1.0, fallbackMode, sharedInputTokens, questionTokens, replyLanguage);
        }

        public DecisionResult(
                Intent intent,
                double confidence,
                double optOutProbability,
                double refusalProbability,
                double escalationProbability,
                double generativeReplyProbability,
                boolean fallbackMode,
                int sharedInputTokens,
                int questionTokens
        ) {
            this(intent, confidence, optOutProbability, refusalProbability, escalationProbability,
                    generativeReplyProbability, 1.0, fallbackMode, sharedInputTokens, questionTokens, null);
        }

        public DecisionResult(
                Intent intent,
                double confidence,
                double optOutProbability,
                double refusalProbability,
                double escalationProbability,
                boolean fallbackMode,
                int sharedInputTokens,
                int questionTokens
        ) {
            this(intent, confidence, optOutProbability, refusalProbability, escalationProbability,
                    intent == Intent.UNKNOWN ? 0.75 : 0.0, 1.0, fallbackMode, sharedInputTokens, questionTokens, null);
        }

        public boolean shouldInvokeGenerativeReply(double threshold) {
            return generativeReplyProbability >= threshold;
        }

        public boolean shouldSuppressReply(double threshold) {
            return replyRequiredProbability < threshold;
        }
    }
}
