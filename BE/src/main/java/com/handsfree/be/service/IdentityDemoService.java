package com.handsfree.be.service;
import java.util.UUID;
/** Read-only illustrative data. Never used as biometric / document verification evidence. */
public interface IdentityDemoService {
 record Profile(String fullName,String documentNumber,String revision) {}
 Profile profile(UUID user,String accountName);
 byte[] image(UUID user,String accountName,String kind);
}
