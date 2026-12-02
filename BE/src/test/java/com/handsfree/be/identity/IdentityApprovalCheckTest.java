package com.handsfree.be.identity;
import com.handsfree.be.repository.*;
import com.handsfree.be.service.*;
import com.handsfree.be.serviceImpl.*;
import com.handsfree.be.properties.IdentityProperties;
import com.handsfree.be.exception.*;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class IdentityApprovalCheckTest {
 AccountAccess access=mock(AccountAccess.class);UserRepository users=mock(UserRepository.class);
 IdentityRepository identities=mock(IdentityRepository.class);IdentitySubmissionRepository submissions=mock(IdentitySubmissionRepository.class);IdentityClaimRepository claims=mock(IdentityClaimRepository.class);
 IdentityProgressRepository progress=mock(IdentityProgressRepository.class);
 IdentityApprovalCheckService checks;IdentityCrypto crypto;UUID actor=UUID.randomUUID(),user=UUID.randomUUID(),old=UUID.randomUUID();
 String evidence(int axis){var v=new double[128];v[axis]=1;return "{\"faceModel\":\"sface-2021dec-128\",\"faceEmbedding\":"+Arrays.toString(v)+"}";}
 IdentityApprovalEvidence row(UUID id,String number,String data,boolean face,long version){
  byte[] encryptedNumber=number==null?null:crypto.encrypt(number),encryptedData=data==null?null:crypto.encrypt(data);
  return new IdentityApprovalEvidence(){public UUID getUserId(){return id;}public long getVersion(){return version;}public boolean getHasFace(){return face;}public byte[] getDocumentNumber(){return encryptedNumber;}public byte[] getDocumentData(){return encryptedData;}};
 }
 UserRepository.AuditActor account(UUID id){return new UserRepository.AuditActor(){public UUID getId(){return id;}public String getFullName(){return "Synthetic "+id;}public String getEmail(){return id+"@example.invalid";}};}
 @BeforeEach void setup(){var p=new IdentityProperties();p.setEncryptionKey(Base64.getEncoder().encodeToString(new byte[32]));crypto=new IdentityCrypto(p);
  checks=new IdentityApprovalCheckServiceImpl(access,users,identities,submissions,claims,progress,crypto,JsonMapper.builder().build());ReflectionTestUtils.setField(checks,"threshold",.55);
  when(users.findAuditActorsByIdIn(anyCollection())).thenReturn(List.of(account(user),account(old)));
 }
 @Test void detectsBothFaceAndNumberEvenInRetainedNonVerifiedEvidence(){
  when(identities.findApprovalEvidence()).thenReturn(List.of(row(old,"012345678901",evidence(0),true,1)));
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",evidence(0),true,2)));
  var check=checks.inspect(actor,user);assertFalse(check.incomplete());assertEquals(Set.of("DOCUMENT","FACE"),new HashSet<>(check.conflicts().stream().map(IdentityApprovalCheckService.Conflict::kind).toList()));
  assertTrue(check.conflicts().stream().allMatch(c->c.userId().equals(old)&&c.email()!=null));assertTrue(check.message().contains("CCCD và"));
  assertThrows(AppException.class,()->checks.requireAcknowledged(actor,user,null));checks.requireAcknowledged(actor,user,check.token());
 }
 @Test void missingDocumentDoesNotSkipFaceComparison(){
  when(identities.findApprovalEvidence()).thenReturn(List.of(row(old,"012345678901",evidence(0),true,0)));
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,null,evidence(0),true,0)));
  var check=checks.inspect(actor,user);assertTrue(check.incomplete());assertTrue(check.conflicts().stream().anyMatch(c->c.kind().equals("FACE")));
 }
 @Test void documentOnlyConflictDoesNotInventAFaceMatch(){
  when(identities.findApprovalEvidence()).thenReturn(List.of(row(old,"012345678901",evidence(1),true,1)));
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",evidence(0),true,2)));
  var check=checks.inspect(actor,user);assertEquals(1,check.conflicts().size());assertEquals("DOCUMENT",check.conflicts().getFirst().kind());
 }
 @Test void retainedFaceIndexDetectsDuplicateWithDifferentDocument(){
  var claim=new com.handsfree.be.entity.IdentityClaim();claim.setOwnerId(old);claim.setDocumentKey(crypto.fingerprint("012345678902"));
  var vector=new double[128];vector[0]=1;claim.setFaceVector(crypto.encrypt(Arrays.toString(vector)));when(claims.findAll()).thenReturn(List.of(claim));
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",evidence(0),true,2)));
  var check=checks.inspect(actor,user);assertEquals(1,check.conflicts().size());assertEquals("FACE",check.conflicts().getFirst().kind());assertFalse(check.incomplete());
 }
 @Test void partiallyScannedAccountUsesStoredCheckpointBeforeBulkApproval(){
  var v=new double[128];v[0]=1;String checkpoint=Base64.getEncoder().encodeToString(("{\"policyVersion\":4,\"reference\":["+Arrays.toString(v)+"]}").getBytes())+".signature";
  when(progress.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",checkpoint,true,1)));
  when(identities.findApprovalEvidence()).thenReturn(List.of(row(old,"012345678901",evidence(0),true,1)));
  var check=checks.inspect(actor,user);assertFalse(check.incomplete());assertEquals(2,check.conflicts().size());
 }
 @Test void ownRetainedDataIsNotReportedAsAnotherAccount(){
  when(identities.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",evidence(0),true,1)));
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",evidence(0),true,2)));
  var check=checks.inspect(actor,user);assertFalse(check.incomplete());assertTrue(check.conflicts().isEmpty());assertFalse(check.requiresAcknowledgement());
 }
 @Test void unindexedOldFaceProducesExplicitIncompleteWarning(){
  when(identities.findApprovalEvidence()).thenReturn(List.of(row(old,"012345678902",null,true,0)));
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",evidence(0),true,0)));
  assertTrue(checks.inspect(actor,user).incomplete());assertTrue(checks.inspect(actor,user).message().contains("chưa thể kết luận"));
 }
 @Test void freshWarningsCannotReuseAnOlderAcknowledgement(){
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,null,null,false,1)));
  var first=checks.inspect(actor,user);
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,null,null,false,2)));
  assertNotEquals(first.token(),checks.inspect(actor,user).token());assertThrows(AppException.class,()->checks.requireAcknowledged(actor,user,first.token()));
 }
 @Test void emptyDossierWarnsButDoesNotFabricateDuplicates(){var c=checks.inspect(actor,user);assertTrue(c.incomplete());assertTrue(c.conflicts().isEmpty());}
 @Test void batchSelectionChecksDuplicatesWithinTheSelection(){
  when(submissions.findApprovalEvidence()).thenReturn(List.of(row(user,"012345678901",evidence(0),true,1),row(old,"012345678901",evidence(0),true,1)));
  assertTrue(checks.inspect(actor,List.of(user,old)).stream().allMatch(c->c.conflicts().size()==2));
 }
 @Test void nonAdminCannotReadBiometricOrDocumentMetadata(){doThrow(new AppException(ErrorCode.FORBIDDEN)).when(access).operator(actor,true);assertThrows(AppException.class,()->checks.inspect(actor,user));verifyNoInteractions(identities,submissions,claims,progress);}
}
