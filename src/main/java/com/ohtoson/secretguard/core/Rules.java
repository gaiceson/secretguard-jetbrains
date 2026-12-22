package com.ohtoson.secretguard.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * SecretGuard rule catalog - 48 detection patterns across AI providers, cloud, version
 * control, payments, messaging/SaaS, auth tokens, private keys, database URIs and generic
 * assignments. Ported one-to-one from the VS Code SecretGuard extension.
 *
 * Order matters: specific, high-confidence rules come first so that overlapping generic /
 * entropy findings are de-duplicated in favour of the specific rule.
 */
public final class Rules {
    private Rules() {}

    /** Heuristic used by the generic (medium-confidence) rules to reject placeholders. */
    public static boolean looksLikeRealSecret(String secret, String fullMatch) {
        return looksLikeRealSecret(secret);
    }

    public static boolean looksLikeRealSecret(String secret) {
        if (secret == null) return false;
        String value = secret.trim();
        if (Entropy.isPlaceholderValue(value)) return false;
        if (Entropy.UUID_PATTERN.matcher(value).matches()) return false;
        if (!hasLetter(value)) return false;
        if (value.matches("(?i)^[a-z][a-z0-9+.-]*://.*") && !value.contains("@")) return false;
        double entropy = Entropy.shannonEntropy(value);
        if (entropy < 2.4) return false;
        if (!hasDigit(value) && entropy < 3.2) return false;
        return true;
    }

    private static boolean hasLetter(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) return true;
        }
        return false;
    }

    private static boolean hasDigit(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '0' && c <= '9') return true;
        }
        return false;
    }

    private static boolean validateAwsSecret(String secret, String fullMatch) {
        return !Entropy.isPlaceholderValue(secret) && Entropy.shannonEntropy(secret) >= 2.8;
    }

    private static boolean validateJwt(String secret, String fullMatch) {
        try {
            String[] parts = secret.split("\\.");
            byte[] decoded = Base64.getUrlDecoder().decode(parts[0]);
            String header = new String(decoded, StandardCharsets.UTF_8);
            return header.stripLeading().startsWith("{");
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean validateUrlPassword(String secret, String fullMatch) {
        if (secret == null) return false;
        String value = secret.trim();
        if (value.isEmpty()) return false;
        if (Entropy.isPlaceholderValue(value)) return false;
        char first = value.charAt(0);
        return first != '<' && first != '{' && first != '%' && first != '$';
    }

    private static Types.SecretRule r(String id, String name, String category, String description,
                                      String regex, String severity, String confidence) {
        return rg(id, name, category, description, regex, 0, 0, severity, confidence, null);
    }

    private static Types.SecretRule rg(String id, String name, String category, String description,
                                       String regex, int flags, int secretGroup,
                                       String severity, String confidence, Types.Validator validator) {
        Types.SecretRule rule = new Types.SecretRule();
        rule.id = id;
        rule.name = name;
        rule.category = category;
        rule.description = description;
        rule.pattern = Pattern.compile(regex, flags);
        rule.secretGroup = secretGroup;
        rule.severity = severity;
        rule.confidence = confidence;
        rule.validate = validator;
        return rule;
    }

    private static final int CI = Pattern.CASE_INSENSITIVE;
    private static final int ML = Pattern.MULTILINE;

    public static final List<Types.SecretRule> SECRET_RULES;
    public static final int RULE_COUNT;

    static {
        List<Types.SecretRule> list = new ArrayList<>();

        /* ------------------------------ AI providers ------------------------------ */
        list.add(r("anthropic-api-key", "Anthropic API key", "ai",
                "Possible Anthropic API key detected.",
                "\\bsk-ant-[A-Za-z0-9_-]{20,}", "error", "high"));
        list.add(r("openrouter-api-key", "OpenRouter API key", "ai",
                "Possible OpenRouter API key detected.",
                "\\bsk-or-v1-[a-fA-F0-9]{48,}\\b", "error", "high"));
        list.add(r("openai-api-key", "OpenAI API key", "ai",
                "Possible OpenAI API key detected.",
                "\\bsk-(?!ant-)(?!or-v1-)(?:proj-|svcacct-|admin-)?[A-Za-z0-9_-]{20,}", "error", "high"));
        list.add(r("google-ai-api-key", "Google AI API key", "ai",
                "Possible Google AI / Gemini API key detected.",
                "\\bAIza[0-9A-Za-z_-]{35}\\b", "error", "high"));
        list.add(r("huggingface-token", "Hugging Face access token", "ai",
                "Possible Hugging Face access token detected.",
                "\\bhf_[A-Za-z0-9]{30,}\\b", "error", "high"));
        list.add(r("replicate-token", "Replicate API token", "ai",
                "Possible Replicate API token detected.",
                "\\br8_[A-Za-z0-9]{30,}\\b", "error", "high"));
        list.add(r("groq-api-key", "Groq API key", "ai",
                "Possible Groq API key detected.",
                "\\bgsk_[A-Za-z0-9]{40,}\\b", "error", "high"));
        list.add(r("perplexity-api-key", "Perplexity API key", "ai",
                "Possible Perplexity API key detected.",
                "\\bpplx-[A-Za-z0-9]{40,}\\b", "error", "high"));

        /* --------------------------------- Cloud --------------------------------- */
        list.add(r("aws-access-key-id", "AWS access key ID", "cloud",
                "Possible AWS access key ID detected.",
                "\\b(?:AKIA|ASIA|ABIA|ACCA)[0-9A-Z]{16}\\b", "error", "high"));
        list.add(rg("aws-secret-access-key", "AWS secret access key", "cloud",
                "Possible AWS secret access key detected.",
                "(?:aws_secret_access_key|awsSecretAccessKey|AWS_SECRET_ACCESS_KEY|aws_secret_key|secretAccessKey|SecretAccessKey)[\"']?\\s*[:=]\\s*[\"']?([A-Za-z0-9/+=]{40})[\"']?",
                0, 1, "error", "high", Rules::validateAwsSecret));
        list.add(rg("azure-storage-account-key", "Azure Storage account key", "cloud",
                "Possible Azure Storage account key detected.",
                "\\bAccountKey=([A-Za-z0-9+/]{40,}={0,2})",
                CI, 1, "error", "high", null));
        list.add(r("digitalocean-token", "DigitalOcean API token", "cloud",
                "Possible DigitalOcean API token detected.",
                "\\bdop_v1_[a-f0-9]{64}\\b", "error", "high"));
        list.add(r("supabase-token", "Supabase access token", "cloud",
                "Possible Supabase personal access token detected.",
                "\\bsbp_[a-f0-9]{40}\\b", "error", "high"));

        /* --------------------------- Version control / dev ----------------------- */
        list.add(r("github-classic-pat", "GitHub personal access token", "vcs",
                "Possible GitHub personal access token detected.",
                "\\bghp_[A-Za-z0-9]{36}\\b", "error", "high"));
        list.add(r("github-oauth-token", "GitHub OAuth access token", "vcs",
                "Possible GitHub OAuth access token detected.",
                "\\bgho_[A-Za-z0-9]{36}\\b", "error", "high"));
        list.add(r("github-app-token", "GitHub App token", "vcs",
                "Possible GitHub App token detected.",
                "\\b(?:ghu|ghs)_[A-Za-z0-9]{36}\\b", "error", "high"));
        list.add(r("github-fine-grained-pat", "GitHub fine-grained personal access token", "vcs",
                "Possible GitHub fine-grained personal access token detected.",
                "\\bgithub_pat_[A-Za-z0-9_]{60,}\\b", "error", "high"));
        list.add(r("gitlab-pat", "GitLab personal access token", "vcs",
                "Possible GitLab personal access token detected.",
                "\\bglpat-[A-Za-z0-9_-]{20,}", "error", "high"));
        list.add(r("npm-access-token", "npm access token", "vcs",
                "Possible npm access token detected.",
                "\\bnpm_[A-Za-z0-9]{36}\\b", "error", "high"));
        list.add(r("pypi-token", "PyPI API token", "vcs",
                "Possible PyPI API token detected.",
                "\\bpypi-[A-Za-z0-9_-]{50,}", "error", "high"));
        list.add(r("rubygems-token", "RubyGems API token", "vcs",
                "Possible RubyGems API token detected.",
                "\\brubygems_[a-f0-9]{48}\\b", "error", "high"));
        list.add(r("docker-hub-pat", "Docker Hub access token", "vcs",
                "Possible Docker Hub personal access token detected.",
                "\\bdckr_pat_[A-Za-z0-9_-]{27,}\\b", "error", "high"));

        /* ------------------------------ Payments --------------------------------- */
        list.add(r("stripe-secret-key", "Stripe secret key", "payment",
                "Possible Stripe secret key detected.",
                "\\b(?:sk|rk)_(?:live|test)_[A-Za-z0-9]{20,}\\b", "error", "high"));
        list.add(r("square-access-token", "Square access token", "payment",
                "Possible Square access token detected.",
                "\\b(?:sq0atp-|sq0csp-)[A-Za-z0-9_-]{20,}\\b", "error", "high"));
        list.add(r("shopify-token", "Shopify access token", "payment",
                "Possible Shopify access token detected.",
                "\\bshp(?:at|ss|ca|pa)_[a-fA-F0-9]{32}\\b", "error", "high"));

        /* ------------------------- Messaging / SaaS tokens ----------------------- */
        list.add(r("slack-token", "Slack token", "saas",
                "Possible Slack token detected.",
                "\\bxox[abprs]-[A-Za-z0-9-]{10,}\\b", "error", "high"));
        list.add(r("slack-webhook", "Slack incoming webhook URL", "saas",
                "Possible Slack webhook URL detected.",
                "https:\\/\\/hooks\\.slack\\.com\\/services\\/[A-Za-z0-9_\\/-]{20,}", "error", "high"));
        list.add(r("discord-bot-token", "Discord bot token", "saas",
                "Possible Discord bot token detected.",
                "\\b(?:mfa\\.[A-Za-z0-9_-]{80,}|(?:MTA|MTE|MTI|MTM|MTQ|MTU|MTY|ND|NT|OD|OT|Mj|Mz)[A-Za-z0-9_-]{20,}\\.[A-Za-z0-9_-]{5,7}\\.[A-Za-z0-9_-]{27,40})\\b",
                "error", "high"));
        list.add(r("discord-webhook", "Discord webhook URL", "saas",
                "Possible Discord webhook URL detected.",
                "https:\\/\\/(?:canary\\.|ptb\\.)?discord(?:app)?\\.com\\/api\\/webhooks\\/\\d+\\/[A-Za-z0-9_-]{20,}", "error", "high"));
        list.add(r("telegram-bot-token", "Telegram bot token", "saas",
                "Possible Telegram bot token detected.",
                "\\b\\d{8,10}:[A-Za-z0-9_-]{35}\\b", "error", "high"));
        list.add(r("twilio-api-key", "Twilio API key", "saas",
                "Possible Twilio API key detected.",
                "\\bSK[0-9a-f]{32}\\b", "warning", "medium"));
        list.add(r("sendgrid-api-key", "SendGrid API key", "saas",
                "Possible SendGrid API key detected.",
                "\\bSG\\.[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}\\b", "error", "high"));
        list.add(r("mailgun-api-key", "Mailgun API key", "saas",
                "Possible Mailgun API key detected.",
                "\\bkey-[0-9a-f]{32}\\b", "warning", "medium"));
        list.add(r("mailchimp-api-key", "Mailchimp API key", "saas",
                "Possible Mailchimp API key detected.",
                "\\b[0-9a-f]{32}-us\\d{1,2}\\b", "error", "high"));
        list.add(r("notion-token", "Notion integration token", "saas",
                "Possible Notion integration token detected.",
                "\\b(?:secret_[A-Za-z0-9]{43}|ntn_[A-Za-z0-9]{40,})\\b", "error", "high"));
        list.add(r("airtable-token", "Airtable personal access token", "saas",
                "Possible Airtable personal access token detected.",
                "\\bpat[A-Za-z0-9]{14}\\.[a-f0-9]{64}\\b", "error", "high"));
        list.add(r("figma-token", "Figma personal access token", "saas",
                "Possible Figma personal access token detected.",
                "\\bfigd_[A-Za-z0-9_-]{40,}", "error", "high"));
        list.add(r("linear-api-key", "Linear API key", "saas",
                "Possible Linear API key detected.",
                "\\blin_api_[A-Za-z0-9]{40}\\b", "error", "high"));

        /* ----------------------- Auth / keys / database URIs --------------------- */
        list.add(rg("jwt", "JSON Web Token (JWT)", "auth",
                "Possible JSON Web Token detected.",
                "\\beyJ[A-Za-z0-9_-]{8,}\\.eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b",
                0, 0, "warning", "medium", Rules::validateJwt));
        list.add(r("private-key-block", "Private key block", "private-key",
                "Private key material detected. Never commit private keys.",
                "(-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY(?: BLOCK)?-----)[\\s\\S]{0,16384}?-----END (?:[A-Z0-9 ]+ )?PRIVATE KEY(?: BLOCK)?-----",
                "error", "high"));
        list.add(r("private-key-header", "Private key header", "private-key",
                "Private key header detected without a matching END marker.",
                "-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY(?: BLOCK)?-----", "error", "high"));
        list.add(rg("bearer-token", "Bearer token", "auth",
                "Possible hard-coded Bearer token detected.",
                "(?:^|[^A-Za-z])authorization[\"']?\\s*[:=]\\s*[\"']?bearer\\s+([A-Za-z0-9._~+\\/=-]{20,})[\"']?",
                CI, 1, "warning", "medium", Rules::looksLikeRealSecret));
        list.add(rg("db-connection-string", "Database URI with password", "database",
                "Database connection string contains an embedded password.",
                "\\b(?:postgres(?:ql)?|mysql|mariadb|mongodb(?:\\+srv)?|rediss?|amqp|amqps|mssql|sqlserver):\\/\\/[^:\\s\\/@'\"`]+:([^@\\s\\/'\"`]{3,})@[^\\s\\/'\"`]+",
                CI, 1, "error", "high", Rules::validateUrlPassword));
        list.add(rg("url-embedded-password", "Password in URL", "auth",
                "URL contains an embedded password.",
                "\\b([a-z][a-z0-9+.-]*):\\/\\/[^:\\s\\/@'\"`]+:([^@\\s\\/'\"`]{3,})@[^\\s\\/'\"`]+",
                CI, 2, "warning", "medium", Rules::validateUrlPassword));
        list.add(rg("oauth-client-secret", "OAuth client secret", "auth",
                "Possible OAuth client secret detected.",
                "(?:client[_-]?secret|clientSecret)[\"']?\\s*[:=]\\s*[\"']([A-Za-z0-9_\\-]{16,})[\"']",
                CI, 1, "error", "medium", Rules::looksLikeRealSecret));

        /* ------------------------- Generic assignments --------------------------- */
        list.add(rg("generic-api-key-assignment", "Hard-coded API key / token", "generic",
                "Possible hard-coded API key or token in an assignment.",
                "(?:api[_-]?key|apikey|secret[_-]?key|secretkey|access[_-]?token|authtoken|auth[_-]?token|bearer[_-]?token|private[_-]?key|token)[\"']?\\s*[:=]\\s*[\"']([A-Za-z0-9_\\-./+=]{12,})[\"']",
                CI, 1, "warning", "medium", Rules::looksLikeRealSecret));
        list.add(rg("generic-password-assignment", "Hard-coded password", "generic",
                "Possible hard-coded password in an assignment.",
                "(?:password|passwd|pwd)[\"']?\\s*[:=]\\s*[\"']([^\"'\\s]{8,})[\"']",
                CI, 1, "warning", "medium", Rules::looksLikeRealSecret));
        list.add(rg("dotenv-secret-assignment", "Secret value in .env-style assignment", "generic",
                "Possible secret value in an environment-style assignment.",
                "^[ \\t]*(?:export[ \\t]+)?([A-Z][A-Z0-9_]*(?:KEY|SECRET|TOKEN|PASSWORD|PASSWD|PWD|CREDENTIAL|AUTH)[A-Z0-9_]*)[ \\t]*=[ \\t]*[\"']?([^\\s\"'#`]{8,})[\"']?",
                ML, 2, "warning", "medium", Rules::looksLikeRealSecret));

        // Placeholder guard for the high-confidence prefix rules: literal filler values such as
        // sk-xxxx... or ...example... should not be reported as leaked secrets.
        // (Notion tokens literally start with secret_, so that rule is exempt.)
        for (Types.SecretRule rule : list) {
            if (rule.validate != null) continue;
            if ("notion-token".equals(rule.id)) continue;
            rule.validate = (secret, fullMatch) -> !Entropy.isPlaceholderValue(secret);
        }

        SECRET_RULES = Collections.unmodifiableList(list);
        RULE_COUNT = list.size();
    }

    public static Types.SecretRule ruleById(String id) {
        for (Types.SecretRule rule : SECRET_RULES) {
            if (rule.id.equals(id)) return rule;
        }
        return null;
    }

    /**
     * Environment variable name hints used by the "process.env" Quick Fix when the
     * surrounding assignment does not carry a meaningful identifier.
     */
    public static final Map<String, String> RULE_ENV_HINTS;

    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("anthropic-api-key", "ANTHROPIC_API_KEY");
        m.put("openrouter-api-key", "OPENROUTER_API_KEY");
        m.put("openai-api-key", "OPENAI_API_KEY");
        m.put("google-ai-api-key", "GOOGLE_API_KEY");
        m.put("huggingface-token", "HUGGINGFACE_TOKEN");
        m.put("replicate-token", "REPLICATE_API_TOKEN");
        m.put("groq-api-key", "GROQ_API_KEY");
        m.put("perplexity-api-key", "PERPLEXITY_API_KEY");
        m.put("aws-access-key-id", "AWS_ACCESS_KEY_ID");
        m.put("aws-secret-access-key", "AWS_SECRET_ACCESS_KEY");
        m.put("azure-storage-account-key", "AZURE_STORAGE_KEY");
        m.put("digitalocean-token", "DIGITALOCEAN_TOKEN");
        m.put("supabase-token", "SUPABASE_ACCESS_TOKEN");
        m.put("github-classic-pat", "GITHUB_TOKEN");
        m.put("github-oauth-token", "GITHUB_TOKEN");
        m.put("github-app-token", "GITHUB_TOKEN");
        m.put("github-fine-grained-pat", "GITHUB_TOKEN");
        m.put("gitlab-pat", "GITLAB_TOKEN");
        m.put("npm-access-token", "NPM_TOKEN");
        m.put("pypi-token", "PYPI_API_TOKEN");
        m.put("rubygems-token", "RUBYGEMS_API_KEY");
        m.put("docker-hub-pat", "DOCKER_HUB_TOKEN");
        m.put("stripe-secret-key", "STRIPE_SECRET_KEY");
        m.put("square-access-token", "SQUARE_ACCESS_TOKEN");
        m.put("shopify-token", "SHOPIFY_ACCESS_TOKEN");
        m.put("slack-token", "SLACK_TOKEN");
        m.put("slack-webhook", "SLACK_WEBHOOK_URL");
        m.put("discord-bot-token", "DISCORD_BOT_TOKEN");
        m.put("discord-webhook", "DISCORD_WEBHOOK_URL");
        m.put("telegram-bot-token", "TELEGRAM_BOT_TOKEN");
        m.put("twilio-api-key", "TWILIO_API_KEY");
        m.put("sendgrid-api-key", "SENDGRID_API_KEY");
        m.put("mailgun-api-key", "MAILGUN_API_KEY");
        m.put("mailchimp-api-key", "MAILCHIMP_API_KEY");
        m.put("notion-token", "NOTION_TOKEN");
        m.put("airtable-token", "AIRTABLE_TOKEN");
        m.put("figma-token", "FIGMA_TOKEN");
        m.put("linear-api-key", "LINEAR_API_KEY");
        m.put("jwt", "JWT_SECRET");
        m.put("private-key-block", "PRIVATE_KEY");
        m.put("private-key-header", "PRIVATE_KEY");
        m.put("bearer-token", "BEARER_TOKEN");
        m.put("db-connection-string", "DB_PASSWORD");
        m.put("url-embedded-password", "URL_PASSWORD");
        m.put("oauth-client-secret", "CLIENT_SECRET");
        m.put("generic-api-key-assignment", "SECRET_KEY");
        m.put("generic-password-assignment", "PASSWORD");
        m.put("dotenv-secret-assignment", "SECRET_KEY");
        m.put("high-entropy-string", "SECRET_KEY");
        RULE_ENV_HINTS = Collections.unmodifiableMap(m);
    }

    /** Returns the env name hint for a rule id, or null. */
    public static String envHint(String ruleId) {
        return ruleId == null ? null : RULE_ENV_HINTS.get(ruleId);
    }

    public static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
