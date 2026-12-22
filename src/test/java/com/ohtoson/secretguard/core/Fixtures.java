package com.ohtoson.secretguard.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Synthetic test tokens. Every token is assembled at runtime with string concatenation
 * so no token-shaped literal exists in the repository (keeps GitHub push protection and
 * secret scanners quiet). Ported from the VS Code SecretGuard test fixtures.
 */
final class Fixtures {
    private Fixtures() {}

    static String j(String... parts) {
        return String.join("", parts);
    }

    static final String HEX32 = j("0123456789abcdef", "0123456789abcdef");
    static final String HEX40 = j(HEX32, "01234567");
    static final String HEX64 = j(HEX32, HEX32);
    static final String B36 = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789";

    static final String anthropic = j("sk", "-", "ant-api03-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-");
    static final String openrouter = j("sk", "-", "or-v1-", "0123456789abcdef", "0123456789abcdef", "0123456789abcdef");
    static final String openai = j("sk", "-", "proj-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcd");
    static final String googleAi = j("AI", "za", "SyA1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q");
    static final String huggingface = j("hf", "_", "AbCdEfGhIjKlMnOpQrStUvWxYz01234567");
    static final String replicate = j("r8", "_", "AbCdEfGhIjKlMnOpQrStUvWxYz01234567");
    static final String groq = j("gsk", "_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefgh");
    static final String perplexity = j("pplx", "-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefgh");
    static final String awsKeyId = j("AKIA", "Z7Q3LMN4P2R5T8W1");
    static final String awsSecret = j("aB3dE6fG9hJ2kL5mN8pQ1rS4tU7vW0xY3zA6bC9dE2fH5");
    static final String azureKey = j("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789+/", "AbCdEf");
    static final String digitalocean = j("dop", "_v1_", HEX64);
    static final String supabase = j("sbp", "_", HEX40);
    static final String githubPat = j("gh", "p_", B36);
    static final String githubOauth = j("gho", "_", B36);
    static final String githubApp = j("ghs", "_", B36);
    static final String githubFineGrained = j("github", "_pat_", "11AbCdEfGhIjKlMnOp_AbCdEfGhIjKlMnOpQrStUvWxYz0123456789AbCdEfGhIjKlMnOp");
    static final String gitlab = j("glpat", "-", "AbCdEfGhIjKlMnOpQrSt");
    static final String npm = j("npm", "_", B36);
    static final String pypi = j("pypi", "-", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789AbCdEfGhIjKlMnOpQrSt");
    static final String rubygems = j("rubygems", "_", HEX40 + "01234567");
    static final String docker = j("dckr", "_pat_", "AbCdEfGhIjKlMnOpQrStUvWxYz0");
    static final String stripe = j("sk", "_live_", "AbCdEfGhIjKlMnOpQrStUvWx");
    static final String square = j("sq0atp", "-", "AbCdEfGhIjKlMnOpQrSt");
    static final String shopify = j("shpat", "_", HEX32);
    static final String slack = j("xoxb", "-", "1234567890", "-", "AbCdEfGhIjKlMnOpQrStUvWx");
    static final String slackWebhook = j("https://hooks.slack.com/", "services/T9K4Q2W8L/B7M3X5P1N/", "AbCdEfGhIjKlMnOpQrStUvWx");
    static final String discordBot = j("MTA", "xAbCdEfGhIjKlMnOpQrSt", ".", "AbCdEf", ".", "AbCdEfGhIjKlMnOpQrStUvWxYz012345");
    static final String discordWebhook = j("https://discord.com/api/", "webhooks/123456789012345678/", "AbCdEfGhIjKlMnOpQrStUvWxYz012345");
    static final String telegram = j("1234567890", ":", "AbCdEfGhIjKlMnOpQrStUvWxYz012345678");
    static final String twilio = j("SK", HEX32);
    static final String sendgrid = j("SG", ".", "AbCdEfGhIjKlMnOpQrStUv", ".", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg");
    static final String mailgun = j("key", "-", HEX32);
    static final String mailchimp = j(HEX32, "-us12");
    static final String notion = j("secret", "_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg");
    static final String airtable = j("pat", "AbCdEfGhIjKlMn", ".", HEX64);
    static final String figma = j("figd", "_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg");
    static final String linear = j("lin_api", "_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcd");
    static final String jwt = j(
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
            ".",
            "eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IlRlc3QgVXNlciIsImlhdCI6MTUxNjIzOTAyMn0",
            ".",
            "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789");
    static final String privateKey = j("-----BEGIN", " RSA PRIVATE KEY-----\n", "MIIEowIBAAKCAQEA7bq9h1x2y3z4\n", "-----END", " RSA PRIVATE KEY-----");
    static final String privateKeyHeader = j("-----BEGIN", " OPENSSH PRIVATE KEY-----");
    static final String bearer = j("AbCdEfGhIjKlMnOpQrStUvWxYz0123");
    static final String dbPassword = j("S3cr3t", "P4ssw0rd");
    static final String urlPassword = j("P4ssw0rd", "N0tSafe");
    static final String clientSecret = j("cs_", "AbCdEfGhIjKlMnOpQrStUvWxYz0123");
    static final String genericApiKey = j("a8f3k29d", "1m4x7p2q9z");
    static final String genericPassword = j("Tr0ub4dor", "&3xK9");
    static final String dotenvValue = j("k9Xp2Lm8", "Qw3Er7Ty5Uz1Vb6Nc4");
    static final String highEntropy = j("k9Xp2Lm8Qw3Er7Ty", "5Uz1Vb6Nc4Hf0Jd2");

    static final class RuleSample {
        final String ruleId;
        final String text;

        RuleSample(String ruleId, String text) {
            this.ruleId = ruleId;
            this.text = text;
        }
    }

    static List<RuleSample> ruleSamples() {
        List<RuleSample> s = new ArrayList<>();
        s.add(new RuleSample("anthropic-api-key", "const key = \"" + anthropic + "\";"));
        s.add(new RuleSample("openrouter-api-key", "const key = \"" + openrouter + "\";"));
        s.add(new RuleSample("openai-api-key", "const key = \"" + openai + "\";"));
        s.add(new RuleSample("google-ai-api-key", "const key = \"" + googleAi + "\";"));
        s.add(new RuleSample("huggingface-token", "const key = \"" + huggingface + "\";"));
        s.add(new RuleSample("replicate-token", "const key = \"" + replicate + "\";"));
        s.add(new RuleSample("groq-api-key", "const key = \"" + groq + "\";"));
        s.add(new RuleSample("perplexity-api-key", "const key = \"" + perplexity + "\";"));
        s.add(new RuleSample("aws-access-key-id", "AWS_ACCESS_KEY_ID=" + awsKeyId));
        s.add(new RuleSample("aws-secret-access-key", "aws_secret_access_key = \"" + awsSecret + "\""));
        s.add(new RuleSample("azure-storage-account-key", "DefaultEndpointsProtocol=https;AccountName=acct;AccountKey=" + azureKey + ";EndpointSuffix=core.windows.net"));
        s.add(new RuleSample("digitalocean-token", "token: " + digitalocean));
        s.add(new RuleSample("supabase-token", "supabase token " + supabase));
        s.add(new RuleSample("github-classic-pat", "GITHUB_TOKEN=" + githubPat));
        s.add(new RuleSample("github-oauth-token", "token = \"" + githubOauth + "\""));
        s.add(new RuleSample("github-app-token", "token = \"" + githubApp + "\""));
        s.add(new RuleSample("github-fine-grained-pat", "token = \"" + githubFineGrained + "\""));
        s.add(new RuleSample("gitlab-pat", "token = \"" + gitlab + "\""));
        s.add(new RuleSample("npm-access-token", "//registry.npmjs.org/:_authToken=" + npm));
        s.add(new RuleSample("pypi-token", "password = \"" + pypi + "\""));
        s.add(new RuleSample("rubygems-token", "key = \"" + rubygems + "\""));
        s.add(new RuleSample("docker-hub-pat", "docker login -p " + docker));
        s.add(new RuleSample("stripe-secret-key", "const stripeKey = \"" + stripe + "\";"));
        s.add(new RuleSample("square-access-token", "const token = \"" + square + "\";"));
        s.add(new RuleSample("shopify-token", "const token = \"" + shopify + "\";"));
        s.add(new RuleSample("slack-token", "const token = \"" + slack + "\";"));
        s.add(new RuleSample("slack-webhook", "const url = \"" + slackWebhook + "\";"));
        s.add(new RuleSample("discord-bot-token", "const token = \"" + discordBot + "\";"));
        s.add(new RuleSample("discord-webhook", "const url = \"" + discordWebhook + "\";"));
        s.add(new RuleSample("telegram-bot-token", "const token = \"" + telegram + "\";"));
        s.add(new RuleSample("twilio-api-key", "const key = \"" + twilio + "\";"));
        s.add(new RuleSample("sendgrid-api-key", "const key = \"" + sendgrid + "\";"));
        s.add(new RuleSample("mailgun-api-key", "const key = \"" + mailgun + "\";"));
        s.add(new RuleSample("mailchimp-api-key", "const key = \"" + mailchimp + "\";"));
        s.add(new RuleSample("notion-token", "const token = \"" + notion + "\";"));
        s.add(new RuleSample("airtable-token", "const token = \"" + airtable + "\";"));
        s.add(new RuleSample("figma-token", "const token = \"" + figma + "\";"));
        s.add(new RuleSample("linear-api-key", "const key = \"" + linear + "\";"));
        s.add(new RuleSample("jwt", "const token = \"" + jwt + "\";"));
        s.add(new RuleSample("private-key-block", privateKey));
        s.add(new RuleSample("private-key-header", privateKeyHeader));
        s.add(new RuleSample("bearer-token", "headers = { Authorization: \"Bearer " + bearer + "\" }"));
        s.add(new RuleSample("db-connection-string", "DATABASE_URL=postgres://appuser:" + dbPassword + "@db.example.com:5432/app"));
        s.add(new RuleSample("url-embedded-password", "const url = \"https://admin:" + urlPassword + "@internal.example.com/panel\";"));
        s.add(new RuleSample("oauth-client-secret", "client_secret = \"" + clientSecret + "\""));
        s.add(new RuleSample("generic-api-key-assignment", "const apiKey = \"" + genericApiKey + "\";"));
        s.add(new RuleSample("generic-password-assignment", "const password = \"" + genericPassword + "\";"));
        s.add(new RuleSample("dotenv-secret-assignment", "INTERNAL_SERVICE_KEY=" + dotenvValue));
        s.add(new RuleSample("high-entropy-string", "const signingValue = \"" + highEntropy + "\";"));
        return s;
    }

    static Map<String, String> sampleByRule() {
        Map<String, String> m = new LinkedHashMap<>();
        for (RuleSample s : ruleSamples()) m.put(s.ruleId, s.text);
        return m;
    }

    /** Benign snippets that must produce zero findings. */
    static final List<String> BENIGN_SAMPLES = Arrays.asList(
            "export const hello = (name: string) => `Hello, ${name}!`;",
            "const API_KEY = process.env.OPENAI_API_KEY;",
            "const apiKey = \"your_api_key_here\";",
            "const token = \"{{ user.token }}\";",
            "const endpoint = \"https://api.example.com/v1/chat/completions\";",
            "const message = \"Please enter a password that is at least eight characters long.\";",
            "const id = \"123e4567-e89b-12d3-a456-426614174000\";",
            "const placeholder = 'sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxx';",
            "export function add(a: number, b: number): number { return a + b; }"
    );
}
