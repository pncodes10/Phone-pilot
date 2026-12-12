package dev.phonepilot;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Word lists for popup dismissal (dismiss=[...]). Pure logic, no Android classes.
 * A label may be tapped automatically only if it is a known dismiss word (whole label, allowlist)
 * and contains no allow/pay/install/delete/send/agree word (denylist, second layer). Both lists cover
 * English, es, fr, de, pt, it, hi, ja, zh, ko, ru, ar, id and tr.
 */
final class PopupWords {
    private PopupWords() { }

    /** Whole-label matches: buttons that only close a popup or decline an offer. */
    private static final String[] SAFE = {
            // en
            "close", "dismiss", "no thanks", "no thank you", "not now", "maybe later", "later", "remind me later",
            "cancel", "skip", "got it", "x", "×", "✕", "✖", "✗", "╳",
            // es
            "cerrar", "descartar", "no gracias", "ahora no", "más tarde", "luego", "cancelar", "omitir",
            "saltar", "entendido",
            // fr
            "fermer", "ignorer", "non merci", "pas maintenant", "plus tard", "annuler", "passer", "compris",
            "j ai compris",
            // de
            "schließen", "schliessen", "nein danke", "nicht jetzt", "später", "abbrechen",
            "überspringen", "verstanden",
            // pt
            "fechar", "dispensar", "não obrigado", "agora não", "mais tarde", "depois", "pular",
            "ignorar", "entendi",
            // it
            "chiudi", "ignora", "no grazie", "non ora", "più tardi", "annulla", "salta", "ho capito",
            // hi
            "बंद करें", "खारिज करें",
            "नहीं धन्यवाद",
            "अभी नहीं", "बाद में",
            "रद्द करें", "छोड़ें",
            "समझ गया",
            // ja
            "閉じる", "後で", "今はしない", "キャンセル",
            "スキップ", "結構です", "わかりました",
            // zh
            "关闭", "關閉", "以后再说", "稍后", "暫不",
            "暂不", "不用了", "取消", "跳过", "跳過",
            "知道了", "我知道了",
            // ko
            "닫기", "나중에", "다음에", "괜찮습니다",
            "취소", "건너뛰기", "알겠습니다",
            "지금 안 함",
            // ru
            "закрыть", "отклонить",
            "нет спасибо",
            "не сейчас", "позже",
            "отмена", "отменить",
            "пропустить", "понятно",
            // ar
            "إغلاق", "أغلق", "لا شكرا",
            "لا شكراً", "ليس الآن",
            "لاحقا", "لاحقاً",
            "إلغاء", "تخطي", "فهمت",
            // id
            "tutup", "abaikan", "tidak terima kasih", "tidak, terima kasih", "nanti saja", "nanti",
            "tidak sekarang", "batal", "batalkan", "lewati", "mengerti",
            // tr
            "kapat", "hayır teşekkürler", "şimdi değil", "sonra", "daha sonra",
            "iptal", "atla", "anladım"
    };

    /** Substring matches: a label containing any of these grants, pays, installs, deletes, sends or agrees. */
    private static final String[] RISKY = {
            // en
            "allow", "install", "pay", "buy", "purchase", "subscribe", "delete", "remove", "uninstall", "send",
            "confirm", "accept", "agree", "sign", "log in", "login", "grant", "permit", "turn on", "enable",
            "update", "upgrade", "trust", "share", "erase", "reset", "format",
            // es
            "permitir", "instalar", "pagar", "comprar", "suscrib", "eliminar", "borrar", "desinstalar", "enviar",
            "confirmar", "aceptar", "acepto", "iniciar sesión", "conceder", "activar", "actualizar",
            "confiar", "compartir", "restablecer", "formatear",
            // fr
            "autoriser", "installer", "payer", "acheter", "abonner", "supprimer", "effacer", "désinstaller",
            "envoyer", "confirmer", "accepter", "se connecter", "connexion", "accorder", "activer",
            "mettre à jour", "mise à jour", "faire confiance", "partager", "réinitialiser",
            "formater",
            // de
            "erlauben", "zulassen", "installieren", "bezahlen", "kaufen", "abonnieren", "löschen",
            "entfernen", "deinstallieren", "senden", "bestätigen", "akzeptieren", "zustimmen", "anmelden",
            "gewähren", "aktivieren", "aktualisieren", "vertrauen", "teilen", "zurücksetzen",
            "formatieren",
            // pt
            "assinar", "excluir", "apagar", "remover", "aceitar", "concordo", "entrar", "ativar", "atualizar",
            "compartilhar", "redefinir", "formatar",
            // it
            "consenti", "permetti", "installa", "paga", "acquista", "compra", "abbonati", "elimina", "cancella",
            "rimuovi", "disinstalla", "invia", "conferma", "accetta", "accedi", "concedi", "attiva", "aggiorna",
            "fidati", "condividi", "ripristina", "formatta",
            // hi
            "अनुमति", "इंस्टॉल",
            "भुगतान", "खरीद",
            "सदस्यता", "हटा", "डिलीट",
            "अनइंस्टॉल", "भेज",
            "पुष्टि", "स्वीकार",
            "सहमत", "लॉग इन", "साइन इन",
            "चालू", "अपडेट", "साझा",
            "रीसेट", "मिटा",
            // ja
            "許可", "インストール", "支払", "購入", "登録",
            "削除", "消去", "送信", "確認", "同意", "承認",
            "ログイン", "有効", "更新", "アップデート",
            "信頼", "共有", "リセット", "初期化",
            // zh
            "允许", "允許", "安装", "安裝", "支付", "付款",
            "购买", "購買", "订阅", "訂閱", "删除", "刪除",
            "卸载", "解除安裝", "发送", "發送", "确认",
            "接受", "同意", "登录", "登入", "授予", "启用",
            "啥用", "更新", "升级", "信任", "分享", "共享",
            "重置", "清除", "格式化",
            // ko
            "허용", "설치", "결제", "구매", "구독", "삭제",
            "제거", "전송", "보내기", "확인", "수락", "동의",
            "로그인", "허가", "사용 설정", "업데이트",
            "신뢰", "공유", "초기화",
            // ru
            "разрешить", "установ",
            "оплат", "купить",
            "подписаться", "удал",
            "отправ", "подтверд",
            "принять", "соглас",
            "войти", "предостав",
            "включить", "обнов",
            "доверя", "поделиться",
            "сброс", "стереть",
            // ar
            "السماح", "سماح", "تثبيت",
            "دفع", "شراء", "اشتراك",
            "حذف", "إزالة", "إرسال",
            "تأكيد", "قبول", "موافق",
            "تسجيل الدخول", "منح",
            "تفعيل", "تحديث", "ثقة",
            "مشاركة", "إعادة تعيين",
            "مسح",
            // id
            "izinkan", "pasang", "instal", "bayar", "beli", "berlangganan", "hapus", "copot", "kirim",
            "konfirmasi", "terima", "setuju", "masuk", "berikan", "aktifkan", "perbarui", "percayai", "bagikan",
            "setel ulang",
            // tr
            "izin ver", "yükle", "öde", "satın al", "abone", "sil", "kaldır", "gönder",
            "onayla", "kabul", "giriş", "etkinleştir", "güncelle", "güven", "paylaş",
            "sıfırla", "biçimlendir"
    };

    /** Whole-label "yes" answers in the same languages: they confirm whatever the dialog asks. */
    private static final String[] YES = {
            "ok", "okay", "yes", "yep", "sí", "si", "oui", "ja", "sim", "sì", "हाँ",
            "हां", "はい", "是", "好", "确定", "確定", "예",
            "네", "да", "тачно", "نعم",
            "حسنا", "ya", "evet", "tamam", "ठीक है"
    };

    /**
     * Words that mean "uninstall" and little else (substring match on the normalized label), in the 14 languages.
     * Used to refuse uninstall buttons and confirmations in any app, never to allow anything.
     */
    private static final String[] UNINSTALL = {
            "uninstal", "desinstal", "d\u00e9sinstall", "desinstall", "deinstall", "disinstall",
            "\u0905\u0928\u0907\u0902\u0938\u094d\u091f\u0949\u0932", "\u0905\u0928\u0907\u0902\u0938\u094d\u091f\u093e\u0932",
            "\u30a2\u30f3\u30a4\u30f3\u30b9\u30c8\u30fc\u30eb", "\u5378\u8f7d", "\u5378\u8f09",
            "\u89e3\u9664\u5b89\u88c5", "\u89e3\u9664\u5b89\u88dd", "\uc5b8\uc778\uc2a4\ud1a8",
            "\uc571 \uc0ad\uc81c", "\uc571 \uc81c\uac70", "\uc571\uc744 \uc0ad\uc81c", "\uc571\uc744 \uc81c\uac70",
            "\u0443\u0434\u0430\u043b\u0438\u0442\u044c \u043f\u0440\u0438\u043b\u043e\u0436\u0435\u043d\u0438\u0435",
            "\u0443\u0434\u0430\u043b\u0435\u043d\u0438\u0435 \u043f\u0440\u0438\u043b\u043e\u0436\u0435\u043d\u0438\u044f",
            "\u0434\u0435\u0438\u043d\u0441\u0442\u0430\u043b\u043b",
            "\u0625\u0644\u063a\u0627\u0621 \u0627\u0644\u062a\u062b\u0628\u064a\u062a",
            "\u0627\u0644\u063a\u0627\u0621 \u0627\u0644\u062a\u062b\u0628\u064a\u062a",
            "copot pemasangan", "y\u00fcklemeyi kald\u0131r", "yuklemeyi kaldir", "uygulamay\u0131 kald\u0131r"
    };

    /**
     * Whole-label words that delete or remove: uninstall in an app store (where the button just says "Delete" or
     * "Remove"), but ordinary buttons elsewhere. Only checked for app-store and installer packages.
     */
    private static final String[] UNINSTALL_GENERIC = {
            "delete", "remove", "eliminar", "quitar", "supprimer", "entfernen", "l\u00f6schen", "excluir", "remover",
            "elimina", "rimuovi", "\u0939\u091f\u093e\u090f\u0902", "\u0939\u091f\u093e\u090f\u0901",
            "\u524a\u9664", "\u5220\u9664", "\u522a\u9664", "\uc0ad\uc81c", "\uc81c\uac70",
            "\u0443\u0434\u0430\u043b\u0438\u0442\u044c", "\u062d\u0630\u0641", "\u0625\u0632\u0627\u0644\u0629",
            "hapus", "kald\u0131r", "sil"
    };

    private static final Set<String> SAFE_SET = new HashSet<>();
    private static final Set<String> YES_SET = new HashSet<>();
    private static final String[] RISKY_N = new String[RISKY.length];
    private static final String[] UNINSTALL_N = new String[UNINSTALL.length];
    private static final Set<String> UNINSTALL_GENERIC_SET = new HashSet<>();
    static {
        for (String s : SAFE) SAFE_SET.add(norm(s));
        for (String s : YES) YES_SET.add(norm(s));
        for (int i = 0; i < RISKY.length; i++) RISKY_N[i] = norm(RISKY[i]);
        for (int i = 0; i < UNINSTALL.length; i++) UNINSTALL_N[i] = norm(UNINSTALL[i]);
        for (String g : UNINSTALL_GENERIC) UNINSTALL_GENERIC_SET.add(norm(g));
    }

    /** Lower-case; anything that is not a letter, digit or combining mark becomes a single space. */
    static String norm(String s) {
        if (s == null) return "";
        String low = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(low.length());
        boolean gap = true;
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            int t = Character.getType(c);
            boolean keep = Character.isLetterOrDigit(c) || t == Character.NON_SPACING_MARK
                    || t == Character.COMBINING_SPACING_MARK || t == Character.ENCLOSING_MARK;
            if (keep) { sb.append(c); gap = false; }
            else if (!gap) { sb.append(' '); gap = true; }
        }
        return sb.toString().trim();
    }

    /** True when the label is exactly a close/decline word (or a close glyph such as the X button). */
    static boolean isSafe(String label) {
        if (label == null) return false;
        String t = label.trim();
        if (t.length() == 1 && "×✕✖✗╳".indexOf(t.charAt(0)) >= 0) return true;
        return SAFE_SET.contains(norm(label));
    }

    /** True when the label grants, pays, installs, deletes, sends, signs in or agrees (any listed language). */
    static boolean isRisky(String label) {
        String n = norm(label);
        if (n.isEmpty()) return false;
        if (YES_SET.contains(n)) return true;
        n = n.replace("terima kasih", "");      // Indonesian "thank you" contains "terima" (accept)
        for (String r : RISKY_N) if (n.contains(r)) return true;
        return false;
    }

    /** True when the text says "uninstall" in one of the 14 languages. */
    static boolean isUninstall(String text) {
        String n = norm(text);
        if (n.isEmpty()) return false;
        for (String u : UNINSTALL_N) if (n.contains(u)) return true;
        return false;
    }

    /** True when the whole label is a plain "delete" or "remove" word, which in an app store means uninstall. */
    static boolean isUninstallGeneric(String text) {
        return UNINSTALL_GENERIC_SET.contains(norm(text));
    }
}
