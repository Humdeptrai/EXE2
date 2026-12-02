package com.handsfree.be.identity;

import com.handsfree.be.HandsFreeApplication;
import com.handsfree.be.constant.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.repository.*;
import com.handsfree.be.service.*;
import com.handsfree.be.serviceImpl.IdentityCrypto;
import com.handsfree.be.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real HTTP/JWT/transactions on isolated H2. No production data or model calls. */
@SpringBootTest(classes=HandsFreeApplication.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:manual-review;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "app.jwt.secret=synthetic-test-secret-000000000000000000000", "app.operator-bootstrap.enabled=false",
    "app.identity.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "logging.level.root=ERROR"
})
class ManualIdentityReviewHttpTest {
    @Value("${local.server.port}") int port;
    @Autowired UserRepository users;
    @Autowired IdentityRepository identities;
    @Autowired IdentityProgressRepository progressRecords;
    @Autowired IdentityClaimRepository identityClaims;
    @Autowired IdentitySubmissionRepository submissions;
    @Autowired IdentityAppealRepository appeals;
    @Autowired IdentityRegistryLockRepository mutex;
    @Autowired IdentityCrypto crypto;
    @Autowired IdentityService service;
    @Autowired IdentityApprovalCheckService approvalChecks;
    @Autowired TransactionTemplate tx;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;
    UUID admin,user,existingOwner,appealId;
    String token;
    User account(UserRole role) {
        return users.saveAndFlush(User.builder().email(UUID.randomUUID()+"@example.invalid").fullName("Synthetic person")
                .role(role).authProvider(AuthProvider.LOCAL).currentMode(UserMode.CONSUMER).build());
    }
    @BeforeEach void setup() {
        tx.executeWithoutResult(status->{
            var lock=new IdentityRegistryLock();lock.setId(1);mutex.saveAndFlush(lock);
            var a=account(UserRole.ADMIN);admin=a.getId();token=jwt.issueTokens(a).accessToken();
            var u=account(UserRole.USER);user=u.getId();u.setLocation("Synthetic location");
            u.setPhone("0"+String.format("%09d",Math.abs(UUID.randomUUID().getLeastSignificantBits()%1_000_000_000)));
            existingOwner=account(UserRole.USER).getId();
            var old=new IdentityVerification();old.setUserId(existingOwner);old.setStatus("VERIFIED");
            old.setDocumentNumber(crypto.encrypt("012345678901"));identities.saveAndFlush(old);
            var active=new IdentityVerification();active.setUserId(user);active.setStatus("REVIEW_REQUIRED");identities.saveAndFlush(active);
            var d=new IdentitySubmission();d.setUserId(user);d.setStatus("REVIEW_REQUIRED");
            d.setSubmittedAt(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
            d.setFrontImage(crypto.encrypt(new byte[]{1}));d.setBackImage(crypto.encrypt(new byte[]{2}));
            d.setFaceImage(crypto.encrypt(new byte[]{3}));d.setSelfieImage(crypto.encrypt(new byte[]{4}));
            d.setDocumentNumber(crypto.encrypt("012345678901"));d.setFullName(crypto.encrypt("Synthetic Name"));
            d.setLive(false);d.setSimilarity(.0);d.setDocumentData(crypto.encrypt("OCR failed; duplicate face and CCCD"));
            submissions.saveAndFlush(d);
            var appeal=new IdentityAppeal();appeal.setUserId(user);appeal.setStatus("REQUESTED");
            appeal.setCreatedAt(Instant.now());appeal.setSubmissionAt(d.getSubmittedAt());appealId=appeals.saveAndFlush(appeal).getId();
        });
    }
    HttpResponse<String> call(String method,String path,Map<String,Object> body,String bearer)throws Exception {
        var b=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path));
        if(bearer!=null)b.header("Authorization","Bearer "+bearer);
        b.header("Content-Type","application/json").method(method,HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(b.build(),HttpResponse.BodyHandlers.ofString());
    }
    Map<String,Object> approval() {
        var d=submissions.findById(user).orElseThrow();
        return Map.of("approved",true,"version",d.getVersion(),"submittedAt",d.getSubmittedAt().toString(),
                "fullName","Synthetic Name","reason","ADMIN inspected all supplied images", "warningToken",approvalChecks.inspect(admin,user).token());
    }
    @Test void duplicateRequiresWarningAcknowledgementAndPreservesOtherAccount()throws Exception {
        var unchecked=new HashMap<>(approval());unchecked.remove("warningToken");
        var blocked=call("POST","/admin/identities/"+user+"/review",unchecked,token);
        assertEquals(409,blocked.statusCode(),blocked.body());
        assertNotEquals("VERIFIED",identities.findById(user).orElseThrow().getStatus());
        assertEquals("REQUESTED",appeals.findById(appealId).orElseThrow().getStatus());
        var check=call("GET","/admin/identities/"+user+"/approval-check",Map.of(),token);
        assertEquals(200,check.statusCode(),check.body());assertTrue(check.body().contains(existingOwner.toString()));assertTrue(check.body().contains("DOCUMENT"));
        var r=call("POST","/admin/identities/"+user+"/review",approval(),token);
        assertEquals(200,r.statusCode(),r.body());
        assertEquals("VERIFIED",identities.findById(user).orElseThrow().getStatus());
        assertEquals("VERIFIED",identities.findById(existingOwner).orElseThrow().getStatus());
        assertEquals("RESOLVED",appeals.findById(appealId).orElseThrow().getStatus());
        assertEquals(admin,appeals.findById(appealId).orElseThrow().getClaimedBy());
        assertTrue(service.eligibility(user).eligible());assertTrue(service.mine(user).documentConfirmed());
    }
    @Test void evidenceChangesInvalidateAcknowledgement()throws Exception {
        var oldApproval=approval();
        tx.executeWithoutResult(s->{var d=submissions.findById(user).orElseThrow();d.setDocumentNumber(crypto.encrypt("098765432109"));});
        var current=submissions.findById(user).orElseThrow();var body=new HashMap<>(oldApproval);body.put("version",current.getVersion());
        var r=call("POST","/admin/identities/"+user+"/review",body,token);assertEquals(409,r.statusCode(),r.body());assertTrue(r.body().contains("40998"));
        assertNotEquals("VERIFIED",identities.findById(user).orElseThrow().getStatus());
    }
    @Test void appealApprovalAlsoRequiresAcknowledgement()throws Exception {
        var body=new HashMap<>(approval());body.remove("warningToken");
        var r=call("POST","/admin/identity-appeals/"+appealId+"/review",body,token);assertEquals(409,r.statusCode(),r.body());
        r=call("POST","/admin/identity-appeals/"+appealId+"/review",approval(),token);assertEquals(200,r.statusCode(),r.body());
    }
    @Test void bulkPreviewDoesNotApproveUntilWarningsAreAcknowledged()throws Exception {
        var request=new HashMap<String,Object>();request.put("all",false);request.put("userIds",List.of(user));request.put("reason","Checked by admin");
        var first=call("POST","/admin/identities/approve-selection",request,token);assertEquals(200,first.statusCode(),first.body());
        var result=json.readTree(first.body()).path("result");assertEquals(0,result.path("approved").asInt());assertEquals(1,result.path("warnings").size());
        assertFalse(users.findById(user).orElseThrow().isIdentityAdminApproved());
        request.put("warningTokens",Map.of(user.toString(),result.path("warnings").get(0).path("token").asString()));
        var last=call("POST","/admin/identities/approve-selection",request,token);assertEquals(200,last.statusCode(),last.body());
        assertEquals(1,json.readTree(last.body()).path("result").path("approved").asInt());assertTrue(users.findById(user).orElseThrow().isIdentityAdminApproved());
    }
    @Test void userCannotReadPrivateApprovalWarnings()throws Exception {
        String userToken=tx.execute(s->jwt.issueTokens(users.findById(user).orElseThrow()).accessToken());
        var r=call("GET","/admin/identities/"+user+"/approval-check",Map.of(),userToken);assertEquals(403,r.statusCode(),r.body());
    }
    HttpResponse<byte[]> image(String path,String bearer)throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path)).header("Authorization","Bearer "+bearer).GET().build();
        return HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofByteArray());
    }
    User demoAccount(){return tx.execute(status->{var u=account(UserRole.USER);u.setIdentityAdminApproved(true);return users.saveAndFlush(u);});}
    String tokenFor(User u){return tx.execute(status->jwt.issueTokens(users.findById(u.getId()).orElseThrow()).accessToken());}
    @Test void verifiedAdminApprovedAccountGetsPrivateIllustrationsWithoutCreatingKycEvidence()throws Exception {
        var approved=demoAccount();String ownToken=tokenFor(approved);long count=identities.count(),claimCount=identityClaims.count();
        var r=call("GET","/admin/identities/"+approved.getId(),Map.of(),token);assertEquals(200,r.statusCode(),r.body());
        var dossier=json.readTree(r.body()).path("result");assertEquals("VERIFIED",dossier.path("verification").path("status").asString());assertEquals(6,dossier.path("demoFields").size());
        assertTrue(dossier.path("documentNumber").asString().startsWith("DEMO-"));assertTrue(dossier.path("similarity").isNull()||dossier.path("similarity").isMissingNode());assertFalse(dossier.path("selfiePresent").asBoolean());
        var mine=json.readTree(call("GET","/identity/me",Map.of(),ownToken).body()).path("result");
        assertEquals(6,mine.path("demoFields").size());assertFalse(mine.path("documentConfirmed").asBoolean());assertFalse(mine.path("selfieVerified").asBoolean());assertFalse(mine.path("selfieUploaded").asBoolean());
        for(String kind:List.of("face","selfie","front","back")){
            var own=image("/identity/me/images/"+kind,ownToken);assertEquals(200,own.statusCode());assertTrue(own.headers().firstValue("content-type").orElse("").startsWith("image/svg+xml"));
            assertTrue(new String(own.body(),java.nio.charset.StandardCharsets.UTF_8).contains("DEMO")||kind.equals("face")||kind.equals("selfie"));
            var adminView=image("/admin/identities/"+approved.getId()+"/images/"+kind,token);assertEquals(200,adminView.statusCode());assertArrayEquals(own.body(),adminView.body());
        }
        assertEquals(count,identities.count());assertEquals(claimCount,identityClaims.count());assertFalse(submissions.existsById(approved.getId()));assertFalse(progressRecords.existsById(approved.getId()));
        var assessment=approvalChecks.inspect(admin,approved.getId());assertTrue(assessment.incomplete());assertTrue(assessment.conflicts().isEmpty());
    }
    @Test void actualVerifiedImagesAndDocumentFieldsAreNeverReplacedByDemo()throws Exception {
        var owner=demoAccount();byte[] actual={1,2,3,4};
        tx.executeWithoutResult(status->{var i=new IdentityVerification();i.setUserId(owner.getId());i.setStatus("VERIFIED");
            i.setFullName(crypto.encrypt("REAL SAVED NAME"));i.setDocumentNumber(crypto.encrypt("098765432109"));i.setDocumentNumberConfirmedAt(Instant.now());i.setSelfieVerifiedAt(Instant.now());
            i.setFaceImage(crypto.encrypt(actual));i.setSelfieImage(crypto.encrypt(actual));i.setFrontImage(crypto.encrypt(actual));i.setBackImage(crypto.encrypt(actual));identities.saveAndFlush(i);});
        String ownToken=tokenFor(owner);var mine=service.mine(owner.getId());assertTrue(mine.demoFields().isEmpty());assertEquals("REAL SAVED NAME",mine.documentFullName());assertEquals("098765432109",mine.documentNumber());
        for(String kind:List.of("face","selfie","front","back")){var r=image("/identity/me/images/"+kind,ownToken);assertEquals(200,r.statusCode());assertArrayEquals(actual,r.body());assertTrue(r.headers().firstValue("content-type").orElse("").startsWith("image/jpeg"));}
        var dossier=service.dossier(admin,owner.getId());assertTrue(dossier.demoFields().isEmpty());
    }
    @Test void partialRealProgressTakesPrecedenceOverSampleFieldsAndImages()throws Exception {
        var owner=demoAccount();byte[] actual={7,8,9};
        tx.executeWithoutResult(status->{var p=new IdentityProgress();p.setUserId(owner.getId());p.setFrontImage(crypto.encrypt(actual));p.setDocumentNumber(crypto.encrypt("098765432108"));progressRecords.saveAndFlush(p);});
        var mine=service.mine(owner.getId());assertEquals("098765432108",mine.documentNumber());assertFalse(mine.demoFields().contains("documentNumber"));assertFalse(mine.demoFields().contains("front"));
        assertEquals("/identity/progress/images/front",mine.frontUrl());assertArrayEquals(actual,service.adminImage(admin,owner.getId(),"front"));
        assertTrue(service.dossier(admin,owner.getId()).demoFields().contains("back"));
    }
    @Test void demoImagesRemainPrivateAndUnverifiedAccountsDoNotGetSyntheticEvidence()throws Exception {
        var owner=demoAccount();var stranger=tx.execute(status->account(UserRole.USER));String strangerToken=tokenFor(stranger);
        var denied=image("/admin/identities/"+owner.getId()+"/images/face",strangerToken);assertEquals(403,denied.statusCode());
        assertEquals(404,image("/identity/me/images/face",strangerToken).statusCode());
        assertEquals(403,call("GET","/admin/identities/"+owner.getId(),Map.of(),strangerToken).statusCode());
    }
    @Test void missingOcrNumberStillCompletesProfile()throws Exception {
        tx.executeWithoutResult(s->submissions.findById(user).orElseThrow().setDocumentNumber(null));
        var r=call("POST","/admin/identities/"+user+"/review",approval(),token);
        assertEquals(200,r.statusCode(),r.body());
        assertTrue(service.mine(user).documentConfirmed());assertTrue(service.mine(user).selfieVerified());assertTrue(service.eligibility(user).eligible());
    }
    @Test void correctingDuplicateNumberThenApprovingUsesLatestVersion()throws Exception {
        var d=submissions.findById(user).orElseThrow();
        var r=call("PATCH","/admin/identities/"+user+"/document-number",
                Map.of("documentNumber","012345678901","reason","Read from image","pending",true,"version",d.getVersion()),token);
        assertEquals(200,r.statusCode(),r.body());
        r=call("POST","/admin/identities/"+user+"/review",approval(),token);assertEquals(200,r.statusCode(),r.body());
    }
    @Test void anotherAdminsClaimStillReturnsConflict()throws Exception {
        tx.executeWithoutResult(s->{var a=appeals.findById(appealId).orElseThrow();a.setStatus("PROCESSING");a.setClaimedBy(UUID.randomUUID());});
        var r=call("POST","/admin/identities/"+user+"/review",approval(),token);assertEquals(409,r.statusCode(),r.body());
    }
    @Test void staleVersionRejectsAndRollsBackAutoClaim()throws Exception {
        var body=new HashMap<>(approval());body.put("version",99);
        var r=call("POST","/admin/identities/"+user+"/review",body,token);assertEquals(409,r.statusCode(),r.body());
        var a=appeals.findById(appealId).orElseThrow();assertEquals("REQUESTED",a.getStatus());assertNull(a.getClaimedBy());
    }
    @Test void missingImageStillRejects()throws Exception {
        tx.executeWithoutResult(s->submissions.findById(user).orElseThrow().setBackImage(null));
        var r=call("POST","/admin/identities/"+user+"/review",approval(),token);assertEquals(409,r.statusCode(),r.body());
    }
    @Test void userCannotApproveOwnIdentity()throws Exception {
        String userToken=tx.execute(s->jwt.issueTokens(users.findById(user).orElseThrow()).accessToken());
        var r=call("POST","/admin/identities/"+user+"/review",approval(),userToken);assertEquals(403,r.statusCode(),r.body());
    }
}
