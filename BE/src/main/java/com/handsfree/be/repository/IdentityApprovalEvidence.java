package com.handsfree.be.repository;
import java.util.UUID;
/** Encrypted document / face evidence for internal comparison. Never returned by an API. */
public interface IdentityApprovalEvidence {
 UUID getUserId(); long getVersion(); byte[] getDocumentNumber(); byte[] getDocumentData(); boolean getHasFace();
}
