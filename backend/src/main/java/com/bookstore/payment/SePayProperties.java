package com.bookstore.payment;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.stream.Stream;

@Component
@ConfigurationProperties(prefix = "app.payments.sepay")
public class SePayProperties {
    private boolean enabled;
    private String webhookApiKey = "";
    private String bankCode = "";
    private String gateway = "";
    private String accountNumber = "";
    private String virtualAccount = "";
    private String accountName = "";

    @PostConstruct
    public void validate() {
        if (enabled && !configured())
            throw new IllegalStateException("SePay requires webhook key and receiving bank/account configuration");
    }

    public boolean configured() {
        return webhookConfigured() && Stream.of(bankCode, accountName)
                .allMatch(value -> value != null && !value.isBlank());
    }

    public boolean webhookConfigured() {
        return Stream.of(webhookApiKey, gateway, accountNumber)
                .allMatch(value -> value != null && !value.isBlank());
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getWebhookApiKey() { return webhookApiKey; }
    public void setWebhookApiKey(String webhookApiKey) { this.webhookApiKey = webhookApiKey; }
    public String getBankCode() { return bankCode; }
    public void setBankCode(String bankCode) { this.bankCode = bankCode; }
    public String getGateway() { return gateway; }
    public void setGateway(String gateway) { this.gateway = gateway; }
    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }
    public String getVirtualAccount() { return virtualAccount; }
    public void setVirtualAccount(String virtualAccount) { this.virtualAccount = virtualAccount; }
    public String getAccountName() { return accountName; }
    public void setAccountName(String accountName) { this.accountName = accountName; }
}
