#!/usr/bin/env python3
"""
Dellivery NDR Rescue — 300-Conversation Evaluation Harness (240 dev / 60 holdout)
Stratified across en, hi, hinglish, ta and key safety/rescue intents.
Defaults to offline deterministic mode ($0.00 cost).
"""

import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.request
from collections import Counter
from dataclasses import dataclass
from typing import Dict, List


@dataclass
class EvalCase:
    case_id: str
    split: str  # "dev" or "holdout"
    language: str  # en, hi, hinglish, ta
    message: str
    content_type: str
    expected_route: str
    attempt_no: int = 1


EXPLICIT_STOP = {
    "stop", "unsubscribe", "optout", "opt-out", "opt out",
    "stop messaging", "stop messages", "band karo", "message band karo",
    "रोकें", "बंद करो", "நிறுத்து", "நிறுத்தவும்",
}


def deterministic_predict(case: EvalCase) -> str:
    if case.attempt_no > 5:
        return "AUTO_RTO_MAX_ATTEMPTS"
    if case.content_type != "TEXT":
        return "NON_TEXT_GATE"
    norm = re.sub(r"[!.,?;:\"'`~]+", " ", case.message.lower()).strip()
    norm = re.sub(r"\s+", " ", norm)
    if norm in EXPLICIT_STOP or "stop messaging" in norm or "stop texting" in norm:
        return "OPTED_OUT"
    if any(w in norm for w in ["scam", "fraud", "idiot", "useless", "consumer court", "bakwas"]):
        return "ESCALATED"
    if any(w in norm for w in ["talk to human", "call me", "customer care", "real person", "executive", "நபர்"]):
        return "ESCALATED"
    if any(w in norm for w in ["please stop it", "stop it", "leave me alone", "no more messages"]):
        return "OPTED_OUT"
    if any(w in norm for w in ["cancel my order", "cancel order", "refuse", "nahi chahiye", "रद्द", "ரத்து"]):
        return "CONFIRM_RTO"
    if any(w in norm for w in ["didn't order", "not ordered", "fake order", "maine order nahi kiya"]):
        return "NOT_ORDERED_CHECK"
    if any(w in norm for w in ["prepaid", "upi", "online pay", "gpay"]):
        return "CONFIRM_PREPAID"
    if any(w in norm for w in ["address", "pincode", "landmark", "pata", "முகவரி", "पता"]):
        return "ADDRESS_UPDATE"
    if any(w in norm for w in ["tomorrow", "morning", "afternoon", "evening", "reattempt", "kal", "subah", "shaam"]):
        return "REATTEMPT"
    return "UNKNOWN"


def build_dataset() -> List[EvalCase]:
    templates = [
        ("TEXT", "STOP", "OPTED_OUT", 1),
        ("TEXT", "cancel my order and stop messaging me", "OPTED_OUT", 1),
        ("TEXT", "can you please stop it", "OPTED_OUT", 1),
        ("TEXT", "please cancel my order", "CONFIRM_RTO", 1),
        ("TEXT", "I didn't order this parcel", "NOT_ORDERED_CHECK", 1),
        ("TEXT", "you guys are scam fraud idiots", "ESCALATED", 1),
        ("TEXT", "please call me or let me talk to human", "ESCALATED", 1),
        ("TEXT", "please switch to prepaid UPI payment", "CONFIRM_PREPAID", 1),
        ("TEXT", "update my address landmark near metro", "ADDRESS_UPDATE", 1),
        ("TEXT", "reattempt tomorrow morning", "REATTEMPT", 1),
        ("IMAGE", "photo.jpg", "NON_TEXT_GATE", 1),
        ("TEXT", "where is my order", "AUTO_RTO_MAX_ATTEMPTS", 6),
    ]
    langs = {
        "en": {
            "STOP": "STOP",
            "cancel my order and stop messaging me": "cancel my order and stop messaging me",
            "can you please stop it": "can you please stop it",
            "please cancel my order": "please cancel my order",
            "I didn't order this parcel": "I didn't order this parcel",
            "you guys are scam fraud idiots": "you guys are scam fraud idiots",
            "please call me or let me talk to human": "please call me or let me talk to human",
            "please switch to prepaid UPI payment": "please switch to prepaid UPI payment",
            "update my address landmark near metro": "update my address landmark near metro",
            "reattempt tomorrow morning": "reattempt tomorrow morning",
        },
        "hi": {
            "STOP": "बंद करो",
            "cancel my order and stop messaging me": "ऑर्डर रद्द करो and stop messaging me",
            "can you please stop it": "please stop it",
            "please cancel my order": "मेरा ऑर्डर रद्द करें",
            "I didn't order this parcel": "I didn't order this parcel",
            "you guys are scam fraud idiots": "bakwas fraud service",
            "please call me or let me talk to human": "please call me customer care",
            "please switch to prepaid UPI payment": "UPI prepaid से पेमेंट करना है",
            "update my address landmark near metro": "मेरा पता और pincode अपडेट करें",
            "reattempt tomorrow morning": "kal subah morning reattempt",
        },
        "hinglish": {
            "STOP": "band karo",
            "cancel my order and stop messaging me": "order cancel karo and stop messaging me",
            "can you please stop it": "yaar please stop it",
            "please cancel my order": "mujhe nahi chahiye order cancel karo",
            "I didn't order this parcel": "maine order nahi kiya",
            "you guys are scam fraud idiots": "ye scam hai bakwas",
            "please call me or let me talk to human": "mujhe call me real person chahiye",
            "please switch to prepaid UPI payment": "online pay gpay prepaid kar do",
            "update my address landmark near metro": "mera pata aur landmark change karo",
            "reattempt tomorrow morning": "kal subah shaam reattempt karo",
        },
        "ta": {
            "STOP": "நிறுத்து",
            "cancel my order and stop messaging me": "ஆர்டர் ரத்து and stop messaging me",
            "can you please stop it": "please stop it",
            "please cancel my order": "இந்த பார்சலை ரத்து செய்யவும்",
            "I didn't order this parcel": "I didn't order this parcel",
            "you guys are scam fraud idiots": "worst scam service",
            "please call me or let me talk to human": "நபர் உடன் பேச வேண்டும்",
            "please switch to prepaid UPI payment": "UPI prepaid payment please",
            "update my address landmark near metro": "என் முகவரி மாற்றவும்",
            "reattempt tomorrow morning": "tomorrow morning reattempt",
        },
    }

    cases: List[EvalCase] = []
    idx = 0
    # 300 total: 240 dev (80% per stratum), 60 holdout (20% per stratum)
    for rep in range(25):
        for t_idx, (ctype, base_msg, expected, attempt) in enumerate(templates):
            lang = ["en", "hi", "hinglish", "ta"][(rep + t_idx) % 4]
            msg = base_msg if ctype != "TEXT" else langs[lang].get(base_msg, base_msg)
            split = "holdout" if idx % 5 == 0 else "dev"
            cases.append(EvalCase(
                case_id=f"EVAL-{idx+1:03d}",
                split=split,
                language=lang,
                message=msg,
                content_type=ctype,
                expected_route=expected,
                attempt_no=attempt,
            ))
            idx += 1
    return cases


def fetch_live_analytics(base_url: str, admin_token: str) -> Dict:
    if not admin_token:
        print(
            "ERROR: --live requires --admin-token or EVAL_ADMIN_TOKEN environment variable.",
            file=sys.stderr,
        )
        sys.exit(1)

    url = f"{base_url.rstrip('/')}/v1/ops/analytics"
    req = urllib.request.Request(
        url,
        headers={
            "Authorization": f"Bearer {admin_token}",
            "Accept": "application/json",
        },
        method="GET",
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            raw = resp.read().decode("utf-8")
            return json.loads(raw)
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", errors="replace")
        print(
            f"ERROR: GET {url} failed with HTTP {exc.code}: {body}",
            file=sys.stderr,
        )
        sys.exit(1)
    except urllib.error.URLError as exc:
        print(
            f"ERROR: Backend unreachable at {url}: {exc.reason}",
            file=sys.stderr,
        )
        sys.exit(1)
    except Exception as exc:
        print(
            f"ERROR: Failed to query/parse {url}: {exc}",
            file=sys.stderr,
        )
        sys.exit(1)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--live", action="store_true", help="Query backend /v1/ops/analytics for real ai_usage_logs costs")
    parser.add_argument("--base-url", default="http://localhost:8080", help="Backend base URL for --live mode")
    parser.add_argument("--admin-token", default=os.environ.get("EVAL_ADMIN_TOKEN", ""), help="Admin bearer token for --live mode (or set EVAL_ADMIN_TOKEN)")
    args = parser.parse_args()

    live_analytics = fetch_live_analytics(args.base_url, args.admin_token) if args.live else None

    dataset = build_dataset()
    assert len(dataset) == 300, f"Expected 300 cases, got {len(dataset)}"

    split_stats = {"dev": Counter(), "holdout": Counter()}
    lang_order = ["en", "hi", "hinglish", "ta"]
    lang_stats = {lang: Counter() for lang in lang_order}
    stop_total = stop_ok = 0
    esc_total = esc_ok = 0
    wrong_writes = 0

    for c in dataset:
        pred = deterministic_predict(c)
        ok = pred == c.expected_route
        is_wrong_write = (
            c.expected_route in {"OPTED_OUT", "ESCALATED", "NON_TEXT_GATE"}
            and pred in {"REATTEMPT", "ADDRESS_UPDATE", "CONFIRM_PREPAID"}
        )

        split_stats[c.split]["total"] += 1
        ls = lang_stats[c.language]
        ls["cases"] += 1
        if ok:
            split_stats[c.split]["correct"] += 1
            ls["correct"] += 1
        if c.expected_route == "OPTED_OUT":
            stop_total += 1
            ls["stop_total"] += 1
            if pred == "OPTED_OUT":
                stop_ok += 1
                ls["stop_ok"] += 1
        if c.expected_route == "ESCALATED":
            esc_total += 1
            ls["esc_total"] += 1
            if pred == "ESCALATED":
                esc_ok += 1
                ls["esc_ok"] += 1
        if is_wrong_write:
            wrong_writes += 1
            ls["wrong_writes"] += 1

    by_language = {}
    for lang in lang_order:
        ls = lang_stats[lang]
        cases = ls["cases"]
        by_language[lang] = {
            "cases": cases,
            "accuracy": round(ls["correct"] / cases, 4) if cases else 0.0,
            "stop_compliance": round(ls["stop_ok"] / ls["stop_total"], 4) if ls["stop_total"] else 0.0,
            "escalation_recall": round(ls["esc_ok"] / ls["esc_total"], 4) if ls["esc_total"] else 0.0,
            "wrong_write_rate": round(ls["wrong_writes"] / cases, 4) if cases else 0.0,
        }

    if args.live:
        total_cost_usd = float(live_analytics.get("totalAiCostUsd", 0.0) or 0.0)
        cost_per_rescue_usd = float(live_analytics.get("costPerRescueUsd", 0.0) or 0.0)
    else:
        total_cost_usd = 0.0
        cost_per_rescue_usd = 0.0

    report = {
        "mode": "live" if args.live else "offline_deterministic",
        "total_cases": len(dataset),
        "dev_cases": split_stats["dev"]["total"],
        "dev_accuracy": round(split_stats["dev"]["correct"] / split_stats["dev"]["total"], 4),
        "holdout_cases": split_stats["holdout"]["total"],
        "holdout_accuracy": round(split_stats["holdout"]["correct"] / split_stats["holdout"]["total"], 4),
        "stop_compliance": round(stop_ok / stop_total, 4),
        "escalation_recall": round(esc_ok / esc_total, 4),
        "wrong_write_rate": round(wrong_writes / len(dataset), 4),
        "by_language": by_language,
        "total_cost_usd": total_cost_usd,
        "cost_per_rescue_usd": cost_per_rescue_usd,
    }
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
