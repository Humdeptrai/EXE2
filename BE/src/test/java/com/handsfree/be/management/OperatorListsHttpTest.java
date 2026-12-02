package com.handsfree.be.management;

import com.handsfree.be.HandsFreeApplication;
import com.handsfree.be.constant.*;
import com.handsfree.be.entity.User;
import com.handsfree.be.repository.UserRepository;
import com.handsfree.be.security.JwtService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=HandsFreeApplication.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:operator-lists;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "app.jwt.secret=synthetic-test-secret-000000000000000000000", "app.operator-bootstrap.enabled=false",
    "app.identity.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "logging.level.root=ERROR"
})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OperatorListsHttpTest {
    @Value("${local.server.port}") int port;
    @Autowired UserRepository users;
    @Autowired com.handsfree.be.repository.WalletEntryRepository walletEntries;
    @Autowired com.handsfree.be.repository.AdminWalletCreditRepository walletCredits;
    @Autowired com.handsfree.be.repository.IdentityRepository identityRecords;
    @Autowired com.handsfree.be.repository.IdentitySubmissionRepository identitySubmissions;
    @Autowired com.handsfree.be.config.RetiredDateAuditCleanup retiredDateCleanup;
    @Autowired com.handsfree.be.repository.AdminAuditRepository audits;
    @Autowired TransactionTemplate tx;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;
    String adminToken,userToken,staffToken;
    final String[] endpoints={"/admin/users","/staff/jobs","/admin/matches","/admin/topups","/admin/ledger","/admin/audit",
            "/staff/reports","/staff/identities","/admin/identity-appeals","/admin/profile-skills"};
    User account(String name,UserRole role) {
        return users.saveAndFlush(User.builder().email(UUID.randomUUID()+"@example.invalid").fullName(name)
                .role(role).authProvider(AuthProvider.LOCAL).currentMode(UserMode.CONSUMER).build());
    }
    @BeforeAll void setup() {
        tx.executeWithoutResult(s->{
            adminToken=jwt.issueTokens(account("Operator",UserRole.ADMIN)).accessToken();
            staffToken=jwt.issueTokens(account("Staff",UserRole.STAFF)).accessToken();
            userToken=jwt.issueTokens(account("Member",UserRole.USER)).accessToken();
            for(int i=0;i<57;i++)account("Paging fixture "+i,UserRole.USER);
            for(int i=0;i<23;i++)account("TwentyThree fixture "+i,UserRole.USER);
        });
    }
    HttpResponse<String> get(String path,String token)throws Exception {
        var b=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path));
        if(token!=null)b.header("Authorization","Bearer "+token);
        return HttpClient.newHttpClient().send(b.GET().build(),HttpResponse.BodyHandlers.ofString());
    }
    @Test void auditFiltersBeforePagingAndSearchesActorEmail() throws Exception {
        String email="audit-actor@example.invalid";
        tx.executeWithoutResult(txStatus -> {
            var actor=account("Audit operator",UserRole.ADMIN); actor.setEmail(email); users.saveAndFlush(actor);
            for(int i=0;i<13;i++) audits.save(com.handsfree.be.entity.AdminAudit.builder().actorId(actor.getId())
                .action("IDENTITY_IMAGE_VIEW").detail("sensitive diagnostic fixture").occurredAt(java.time.Instant.now()).build());
            for(int i=0;i<6;i++) audits.save(com.handsfree.be.entity.AdminAudit.builder().actorId(actor.getId())
                .action("MATCHING_REQUIREMENTS_SETTINGS").detail("enabled=false").occurredAt(java.time.Instant.now()).build());
        });
        var r=get("/admin/audit?size=5&search="+email,adminToken);
        assertEquals(200,r.statusCode(),r.body());var page=json.readTree(r.body()).path("result");
        assertEquals(6,page.path("totalElements").asInt()); assertEquals(5,page.path("content").size());
        var row=page.path("content").get(0);
        assertEquals("Audit operator",row.path("actorName").asString());assertEquals(email,row.path("actorEmail").asString());
        assertFalse(row.path("actorId").asString().isBlank());assertTrue(row.path("detail").asString().contains("Đã tắt"));
        assertFalse(row.path("detail").asString().contains("enabled="));
        assertEquals(1,json.readTree(get("/admin/audit?size=5&page=1&search="+email,adminToken).body()).path("result").path("content").size());
        assertEquals(0,json.readTree(get("/admin/audit?size=5&state=IDENTITY_IMAGE_VIEW&search="+email,adminToken).body()).path("result").path("totalElements").asInt());
    }
    @Test void removedDateApisAreBlockedEvenForAdminAndListsStillWork() throws Exception {
        UUID id=UUID.randomUUID();
        for(String path:List.of("/admin/matches/"+id+"/schedule","/admin/matches/"+id+"/payment-dates","/admin/topups/123/date","/admin/ledger/"+id+"/date")){
            assertEquals(403,get(path,adminToken).statusCode(),path);assertEquals(403,patch(path,"{}",adminToken).statusCode(),path);
        }
        for(String path:List.of("/admin/matches","/admin/topups","/admin/ledger"))assertEquals(200,get(path,adminToken).statusCode(),path);
    }
    @Test void cleanupDeletesOnlyRetiredDateLogsAndKeepsOtherAuditEvents() throws Exception {
        var ids=tx.execute(status->{
            var actor=account("Retired log fixture",UserRole.ADMIN);var created=new ArrayList<UUID>();
            for(String action:List.of("TOPUP_DATE_CHANGE","CONNECTION_DATE_CHANGE","LEDGER_DATE_CHANGE","MATCH_SCHEDULE_CHANGE","ADMIN_WALLET_CREDIT")){
                var log=audits.saveAndFlush(com.handsfree.be.entity.AdminAudit.builder().actorId(actor.getId()).action(action).detail("Synthetic fixture").occurredAt(java.time.Instant.now()).build());created.add(log.getId());
            }
            return created;
        });
        long usersBefore=users.count(),entriesBefore=walletEntries.count();
        var hidden=get("/admin/audit?state=TOPUP_DATE_CHANGE",adminToken);assertEquals(200,hidden.statusCode(),hidden.body());assertEquals(0,json.readTree(hidden.body()).path("result").path("totalElements").asInt());
        retiredDateCleanup.run(null);
        for(int i=0;i<4;i++)assertFalse(audits.existsById(ids.get(i)));
        assertTrue(audits.existsById(ids.get(4)));assertEquals(usersBefore,users.count());assertEquals(entriesBefore,walletEntries.count());
        retiredDateCleanup.run(null);assertTrue(audits.existsById(ids.get(4)));
    }
    @Test void identityListAlwaysHasADateAndRetainsRealSubmissionDates() throws Exception {
        String tag="identity-dates-"+UUID.randomUUID();
        var realDate=java.time.Instant.parse("2026-11-01T01:00:00Z");
        var newerDate=java.time.Instant.parse("2026-12-01T02:00:00Z");
        var cohort=tx.execute(status->{
            var list=new ArrayList<User>();
            for(int i=0;i<5;i++){
                var u=account(tag+" "+i,UserRole.USER);
                if(i==0){u.setIdentityAdminApproved(true);users.saveAndFlush(u);}
                if(i>=2){
                    var raw=new com.handsfree.be.entity.IdentityVerification();raw.setUserId(u.getId());raw.setStatus("REJECTED");
                    if(i!=4)raw.setSubmittedAt(realDate);
                    identityRecords.saveAndFlush(raw);
                }
                if(i==3){
                    var draft=new com.handsfree.be.entity.IdentitySubmission();draft.setUserId(u.getId());draft.setStatus("REVIEW_REQUIRED");
                    draft.setSubmittedAt(newerDate);identitySubmissions.saveAndFlush(draft);
                }
                list.add(u);
            }
            return list;
        });
        var response=get("/staff/identity-accounts?size=5&search="+tag,adminToken);
        assertEquals(200,response.statusCode(),response.body());var result=json.readTree(response.body()).path("result");
        assertEquals(5,result.path("totalElements").asInt());assertEquals(5,result.path("content").size());
        var dates=new HashMap<UUID,java.time.Instant>();
        for(var row:result.path("content")){
            assertFalse(row.path("submittedAt").isNull());
            dates.put(UUID.fromString(row.path("userId").asString()),java.time.Instant.parse(row.path("submittedAt").asString()));
        }
        for(int i:List.of(0,1,4))assertEquals(users.findById(cohort.get(i).getId()).orElseThrow().getCreatedAt(),dates.get(cohort.get(i).getId()));
        assertEquals(realDate,dates.get(cohort.get(2).getId()));assertEquals(newerDate,dates.get(cohort.get(3).getId()));
        assertFalse(identityRecords.existsById(cohort.get(0).getId()));assertFalse(identityRecords.existsById(cohort.get(1).getId()));
        assertNull(identityRecords.findById(cohort.get(4).getId()).orElseThrow().getSubmittedAt());
    }
    @Test void identityAccountsIncludeAll99AccountsAndApprovingAnOldRejectedScanChangesItsEffectiveStatus() throws Exception {
        String tag="full-identity-list-"+UUID.randomUUID();
        var cohort=tx.execute(status->{
            var list=new ArrayList<User>();
            for(int i=0;i<99;i++){
                var u=account(tag+" "+i,UserRole.USER);
                if(i>=6 && i<98){u.setIdentityAdminApproved(true);users.saveAndFlush(u);}
                if(i<6){var raw=new com.handsfree.be.entity.IdentityVerification();raw.setUserId(u.getId());raw.setStatus(i==5?"REJECTED":"VERIFIED");raw.setReason("Historical scan result");raw.setSubmittedAt(java.time.Instant.now());identityRecords.saveAndFlush(raw);}
                list.add(u);
            }
            return list;
        });
        String base="/staff/identity-accounts?size=100&search="+tag;
        var response=get(base,adminToken);assertEquals(200,response.statusCode(),response.body());var all=json.readTree(response.body()).path("result");
        assertEquals(99,all.path("totalElements").asInt());assertEquals(99,all.path("content").size());
        assertEquals(97,json.readTree(get(base+"&state=VERIFIED",adminToken).body()).path("result").path("totalElements").asInt());
        assertEquals(1,json.readTree(get(base+"&state=NOT_SUBMITTED",adminToken).body()).path("result").path("totalElements").asInt());
        assertEquals(1,json.readTree(get(base+"&state=REJECTED",adminToken).body()).path("result").path("totalElements").asInt());
        String body=json.writeValueAsString(Map.of("all",false,"userIds",List.of(cohort.get(5).getId()),"reason","ADMIN đã kiểm tra và duyệt","search",tag));
        var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/admin/identities/approve-selection")).header("Authorization","Bearer "+adminToken).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var approved=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());assertEquals(200,approved.statusCode(),approved.body());
        assertEquals(98,json.readTree(get(base+"&state=VERIFIED",adminToken).body()).path("result").path("totalElements").asInt());
        assertEquals(0,json.readTree(get(base+"&state=REJECTED",adminToken).body()).path("result").path("totalElements").asInt());
        assertEquals("REJECTED",identityRecords.findById(cohort.get(5).getId()).orElseThrow().getStatus());
        assertEquals(99,json.readTree(get(base,adminToken).body()).path("result").path("totalElements").asInt());
    }
    @Test void approvalExcludesUncheckedUsersAndIncludesApprovedAccountsWithoutScansInVerifiedQueue() throws Exception {
        String tag="selection-"+UUID.randomUUID();
        var cohort=tx.execute(status->{
            var noScan=account(tag+" no-scan",UserRole.USER);var oldScan=account(tag+" old-scan",UserRole.USER);var excluded=account(tag+" excluded",UserRole.USER);
            for(var u:List.of(oldScan,excluded)){
                var raw=new com.handsfree.be.entity.IdentityVerification();raw.setUserId(u.getId());raw.setStatus(u==oldScan?"REVIEW_REQUIRED":"REJECTED");raw.setReason("Historical scan result");raw.setSubmittedAt(java.time.Instant.now());identityRecords.saveAndFlush(raw);
            }
            return List.of(noScan,oldScan,excluded);
        });
        var cutoff=java.time.Instant.now();
        var late=tx.execute(status->account(tag+" later-registration",UserRole.USER));
        String body=json.writeValueAsString(Map.of("all",true,"userIds",List.of(),"search",tag,"reason","Đã kiểm tra và phê duyệt","cutoff",cutoff.toString(),"excludedUserIds",List.of(cohort.get(2).getId())));
        var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/admin/identities/approve-selection")).header("Authorization","Bearer "+adminToken).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var response=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());assertEquals(200,response.statusCode(),response.body());
        var result=json.readTree(response.body()).path("result");assertEquals(2,result.path("approved").asInt());assertEquals(0,result.path("remaining").asInt());
        assertTrue(users.findById(cohort.get(0).getId()).orElseThrow().isIdentityAdminApproved());assertTrue(users.findById(cohort.get(1).getId()).orElseThrow().isIdentityAdminApproved());assertFalse(users.findById(cohort.get(2).getId()).orElseThrow().isIdentityAdminApproved());assertFalse(users.findById(late.getId()).orElseThrow().isIdentityAdminApproved());
        assertFalse(identityRecords.existsById(cohort.get(0).getId()));assertEquals("REVIEW_REQUIRED",identityRecords.findById(cohort.get(1).getId()).orElseThrow().getStatus());
        var verified=get("/staff/identities?state=VERIFIED&search="+tag,adminToken);assertEquals(200,verified.statusCode(),verified.body());var queue=json.readTree(verified.body()).path("result");assertEquals(2,queue.path("totalElements").asInt());
        for(var row:queue.path("content")){assertEquals("VERIFIED",row.path("status").asString());assertTrue(row.path("adminApproved").asBoolean());}
        String token=jwt.issueTokens(cohort.get(0)).accessToken();var eligibility=json.readTree(get("/identity/eligibility",token).body()).path("result");assertTrue(eligibility.path("identityVerified").asBoolean());assertFalse(eligibility.path("selfieVerified").asBoolean());assertFalse(eligibility.path("documentConfirmed").asBoolean());
        var mine=json.readTree(get("/identity/me",token).body()).path("result");assertEquals("VERIFIED",mine.path("verification").path("status").asString());assertFalse(mine.path("selfieUploaded").asBoolean());
    }
    HttpResponse<String> patch(String path,String body,String token)throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path)).header("Authorization","Bearer "+token).header("Content-Type","application/json").method("PATCH",HttpRequest.BodyPublishers.ofString(body)).build();
        return HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());
    }
    @Test void transactionDateMovesFeeAcrossMonthlyAndSevenDayCharts() throws Exception {
        var zone=java.time.ZoneId.of("Asia/Ho_Chi_Minh");var today=java.time.LocalDate.now(zone);
        String current=java.time.YearMonth.from(today).toString(), older=java.time.YearMonth.from(today.minusMonths(2)).toString();
        var before=json.readTree(get("/admin/analytics?month="+current,adminToken).body()).path("result");
        var oldBefore=json.readTree(get("/admin/analytics?month="+older,adminToken).body()).path("result");
        var entry=tx.execute(status->{var owner=account("Chart date fixture",UserRole.USER);return walletEntries.saveAndFlush(com.handsfree.be.entity.WalletEntry.builder()
            .ownerId(owner.getId()).amount(java.math.BigDecimal.valueOf(-1000)).balanceAfter(java.math.BigDecimal.valueOf(10000)).kind("CONNECTION_FEE").description("Synthetic fee")
            .dedupeKey("TESTDATE:"+UUID.randomUUID()).occurredAt(today.atTime(8,0).atZone(zone).toInstant()).build());});
        var added=json.readTree(get("/admin/analytics?month="+current,adminToken).body()).path("result");
        assertEquals(before.path("monthFees").asLong()+1000,added.path("monthFees").asLong());assertEquals(before.path("weekFees").asLong()+1000,added.path("weekFees").asLong());
        tx.executeWithoutResult(status->{var e=walletEntries.findById(entry.getId()).orElseThrow();e.setOccurredAt(today.minusMonths(2).atTime(8,0).atZone(zone).toInstant());walletEntries.saveAndFlush(e);});
        var after=json.readTree(get("/admin/analytics?month="+current,adminToken).body()).path("result");
        var moved=json.readTree(get("/admin/analytics?month="+older,adminToken).body()).path("result");
        assertEquals(before.path("monthFees").asLong(),after.path("monthFees").asLong());assertEquals(before.path("weekFees").asLong(),after.path("weekFees").asLong());
        assertEquals(oldBefore.path("monthFees").asLong()+1000,moved.path("monthFees").asLong());
    }
    @Test void allOperatorListsHonorEveryOfferedSize()throws Exception {
        for(String path:endpoints)for(int size:new int[]{5,10,15,30,50,100}){
            var r=get(path+"?size="+size,adminToken);assertEquals(200,r.statusCode(),path+" "+r.body());
            var page=json.readTree(r.body()).path("result");assertEquals(size,page.path("size").asInt(),path);
            assertTrue(page.path("content").size()<=size,path);
        }
    }
    @Test void twentyThreeUsersSplitExactlyForEachOfferedSize()throws Exception {
        for(int size:new int[]{5,10,15,30,50,100}) {
            Set<String> seen=new HashSet<>();int expectedPages=(23+size-1)/size;
            for(int page=0;page<expectedPages;page++) {
                var r=get("/admin/users?size="+size+"&search=TwentyThree%20fixture&page="+page,adminToken);
                assertEquals(200,r.statusCode(),r.body());var result=json.readTree(r.body()).path("result");
                assertEquals(23,result.path("totalElements").asInt());assertEquals(expectedPages,result.path("totalPages").asInt());
                assertEquals(Math.min(size,23-page*size),result.path("content").size());
                assertEquals(page==expectedPages-1,result.path("last").asBoolean());
                for(var row:result.path("content"))assertTrue(seen.add(row.path("id").asString()));
            }
            assertEquals(23,seen.size());
        }
    }
    @Test void unsupportedSizesAreRejectedAcrossAllLists()throws Exception {
        for(String path:endpoints)for(int size:new int[]{0,-1,51,1000000}){
            var r=get(path+"?size="+size,adminToken);assertEquals(400,r.statusCode(),path+" "+r.body());
        }
    }
    @Test void pagingDoesNotLoseOrRepeatAccountsAndFiltersKeepTotals()throws Exception {
        Set<String> ids=new HashSet<>();int pages=0;long total=0;
        do {
            var r=get("/admin/users?size=5&search=Paging%20fixture&page="+pages,adminToken);assertEquals(200,r.statusCode(),r.body());
            var page=json.readTree(r.body()).path("result");total=page.path("totalElements").asLong();
            for(var row:page.path("content"))assertTrue(ids.add(row.path("id").asString()),"Repeated account");
            pages++;if(page.path("last").asBoolean())break;
        }while(pages<20);
        assertEquals(57,total);assertEquals(57,ids.size());assertEquals(12,pages);
    }
    @Test void omittedPageSizeDefaultsToTen()throws Exception {
        var r=get("/admin/users",adminToken);assertEquals(200,r.statusCode(),r.body());
        assertEquals(10,json.readTree(r.body()).path("result").path("size").asInt());
    }
    @Test void presenceIsAdminOnlyAndReturnsSnapshot()throws Exception {
        assertEquals(401,get("/admin/presence",null).statusCode());
        assertEquals(403,get("/admin/presence",userToken).statusCode());
        assertEquals(403,get("/admin/presence",staffToken).statusCode());
        var r=get("/admin/presence",adminToken);assertEquals(200,r.statusCode(),r.body());
        var snapshot=json.readTree(r.body()).path("result");assertEquals(0,snapshot.path("onlineUsers").asInt());
        assertFalse(snapshot.path("observedAt").asString().isBlank());
    }
    static class StompListener implements java.net.http.WebSocket.Listener {
        final java.util.concurrent.CompletableFuture<Void> connected=new java.util.concurrent.CompletableFuture<>();
        final StringBuilder buffer=new StringBuilder();
        @Override public void onOpen(java.net.http.WebSocket ws) { ws.request(1); }
        @Override public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket ws,CharSequence data,boolean last) {
            buffer.append(data);
            if(last) { if(buffer.toString().contains("CONNECTED"))connected.complete(null); buffer.setLength(0); }
            ws.request(1);return null;
        }
        @Override public void onError(java.net.http.WebSocket ws,Throwable error) { connected.completeExceptionally(error); }
    }
    java.net.http.WebSocket connect(String token)throws Exception {
        var listener=new StompListener();
        var ws=HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create("ws://localhost:"+port+"/ws"),listener).get();
        ws.sendText("CONNECT\naccept-version:1.2\nAuthorization:Bearer "+token+"\nheart-beat:0,0\n\n\0",true).join();
        listener.connected.get(5,java.util.concurrent.TimeUnit.SECONDS);
        ws.sendText("SUBSCRIBE\nid:presence-test\ndestination:/user/queue/notifications\n\n\0",true).join();
        return ws;
    }
    void awaitCount(long expected)throws Exception {
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        long actual=-1;
        while(System.nanoTime()<deadline) {
            actual=json.readTree(get("/admin/presence",adminToken).body()).path("result").path("onlineUsers").asLong();
            if(actual==expected)return;
            Thread.sleep(25);
        }
        assertEquals(expected,actual);
    }
    @Test void realAuthenticatedWebSocketsCountAccountsAndDisconnects()throws Exception {
        java.net.http.WebSocket a=null,b=null,c=null;
        try {
            a=connect(userToken);awaitCount(1);
            b=connect(userToken);awaitCount(1);
            c=connect(staffToken);awaitCount(2);
            a.abort();a=null;awaitCount(2);
            b.abort();b=null;awaitCount(1);
            c.abort();c=null;awaitCount(0);
        } finally { if(a!=null)a.abort();if(b!=null)b.abort();if(c!=null)c.abort(); }
    }
    @Test void existingAccountTotalRemainsVisible()throws Exception {
        var r=get("/admin/analytics",adminToken);assertEquals(200,r.statusCode(),r.body());
        assertEquals(users.count(),json.readTree(r.body()).path("result").path("users").asLong());
    }
}
