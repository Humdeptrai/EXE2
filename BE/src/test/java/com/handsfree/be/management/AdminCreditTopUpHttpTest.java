package com.handsfree.be.management;

import com.handsfree.be.HandsFreeApplication;
import com.handsfree.be.constant.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.repository.*;
import com.handsfree.be.security.JwtService;
import com.handsfree.be.service.AdminWalletService;
import com.handsfree.be.serviceImpl.*;
import com.handsfree.be.config.AdminCreditTopUpBackfill;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=HandsFreeApplication.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
 "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:credit-topups;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
 "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
 "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
 "app.jwt.secret=synthetic-test-secret-000000000000000000000", "app.operator-bootstrap.enabled=false",
 "app.identity.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "logging.level.root=ERROR"
})
class AdminCreditTopUpHttpTest {
 @Value("${local.server.port}") int port;
 @Autowired UserRepository users;
 @Autowired WalletEntryRepository entries;
 @Autowired WalletTopUpRepository orders;
 @Autowired AdminWalletCreditRepository credits;
 @Autowired AdminWalletService adminWallet;
 @Autowired AdminCreditTopUpBackfill backfill;
 @Autowired WalletService wallet;
 @Autowired OperatorAnalyticsService analytics;
 @Autowired NotificationRepository notifications;
 @Autowired AdminAuditRepository audit;
 @Autowired TransactionTemplate tx;
 @Autowired JwtService jwt;
 @Autowired ObjectMapper json;
 @Autowired JobCategoryRepository categories;
 @Autowired JobPostRepository jobs;
 @Autowired JobInterestRepository interests;
 @Autowired JobMatchRepository matches;
 User admin;
 String adminToken;
 static final Instant START=Instant.parse("2026-10-31T17:00:00Z");
 @BeforeEach void setup(){
  credits.deleteAll(); entries.deleteAll(); orders.deleteAll();
  admin=account("Admin",UserRole.ADMIN,UserMode.CONSUMER);adminToken=jwt.issueTokens(admin).accessToken();
 }
 User account(String name,UserRole role,UserMode mode){
  return users.saveAndFlush(User.builder().fullName(name).email(UUID.randomUUID()+"@example.invalid")
   .role(role).currentMode(mode).authProvider(AuthProvider.LOCAL).active(true).build());
 }
 HttpResponse<String> get(String path,String token)throws Exception{
  return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path))
   .header("Authorization","Bearer "+token).GET().build(),HttpResponse.BodyHandlers.ofString());
 }
 HttpResponse<String> credit(User u,AdminWalletService.Credit request,String token)throws Exception{
  return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/admin/users/"+u.getId()+"/wallet-credits"))
   .header("Authorization","Bearer "+token).header("Content-Type","application/json")
   .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(request))).build(),HttpResponse.BodyHandlers.ofString());
 }
 BigDecimal money(Object value){return new BigDecimal(value.toString());}
 @Test void threeCreditsAppearAsPaidUserTopupsAndExactlyThirtyThousandInCharts()throws Exception{
  for(int i=0;i<3;i++){
   var u=account("Credit fixture "+i,UserRole.USER,UserMode.CONSUMER);
   var r=new AdminWalletService.Credit(UUID.randomUUID(),new BigDecimal("10000"),"Personal project topup fixture",null,null);
   var response=credit(u,r,adminToken);assertEquals(200,response.statusCode(),response.body());
   assertEquals(200,credit(u,r,adminToken).statusCode());
   assertEquals(0,new BigDecimal("10000").compareTo(users.findById(u.getId()).orElseThrow().getWalletBalance()));
   var token=jwt.issueTokens(u).accessToken();
   var history=json.readTree(get("/wallet/entries",token).body()).path("result").path("content");
   assertEquals(1,history.size());assertEquals("TOPUP",history.get(0).path("kind").asString());
   assertTrue(history.get(0).path("description").asString().startsWith("Nạp tiền thành công"));
   var list=json.readTree(get("/wallet/topups",token).body()).path("result").path("content");
   assertEquals(1,list.size());var order=list.get(0);assertEquals("PAID",order.path("status").asString());
   assertEquals(history.get(0).path("occurredAt").asString(),order.path("createdAt").asString());
   assertEquals(order.path("createdAt").asString(),order.path("creditedAt").asString());
   var date=Instant.parse(order.path("creditedAt").asString());assertFalse(date.isBefore(START));assertFalse(date.isAfter(Instant.now()));
   var notices=notifications.findAllByRecipient_IdOrderByCreatedAtDesc(u.getId(),PageRequest.of(0,20));
   assertEquals(1,notices.getTotalElements());assertEquals("Nạp tiền thành công",notices.getContent().getFirst().getTitle());
   var forbidden=credit(u,new AdminWalletService.Credit(UUID.randomUUID(),new BigDecimal("10000"),r.reason(),null,null),token);
   assertEquals(403,forbidden.statusCode());
  }
  assertEquals(3,orders.count());assertEquals(3,entries.count());
  var topupList=json.readTree(get("/admin/topups?state=PAID",adminToken).body()).path("result");
  assertEquals(3,topupList.path("totalElements").asInt());
  BigDecimal monthlySum=BigDecimal.ZERO;
  for(String month:List.of("2026-11","2026-12")){
   var report=analytics.admin(month);BigDecimal daily=BigDecimal.ZERO;
   for(var day:(List<Map<String,Object>>)report.get("daily")){
    BigDecimal expected=entries.findAll().stream().filter(e->e.getOccurredAt().atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate().toString().equals(day.get("date"))).map(WalletEntry::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);
    assertEquals(0,expected.compareTo(money(day.get("topups"))));daily=daily.add(money(day.get("topups")));
   }
   assertEquals(0,daily.compareTo(money(report.get("monthTopups"))));monthlySum=monthlySum.add(daily);
   assertEquals(0,new BigDecimal("30000").compareTo(money(report.get("topups"))));
  }
  assertEquals(0,new BigDecimal("30000").compareTo(monthlySum));
 }
 @Test void backfillKeepsBalancesRealAuditAndPayosIdempotencyAndDoesNotRerandomize(){
  var u=account("Historical fixture",UserRole.USER,UserMode.PROVIDER);
  Instant real=Instant.parse("2026-12-03T01:00:00Z");
  tx.executeWithoutResult(s->{
   var managed=users.findById(u.getId()).orElseThrow();managed.setWalletBalance(new BigDecimal("20000"));
   for(boolean linked:List.of(false,true)){
    UUID request=UUID.randomUUID();Long code=null;
    if(linked)code=orders.saveAndFlush(WalletTopUp.builder().ownerId(u.getId()).requestId(UUID.randomUUID())
     .amount(new BigDecimal("10000")).status("PAID").createdAt(real.minusSeconds(300)).creditedAt(real).paymentLinkId("fixture-link").build()).getOrderCode();
    var c=new AdminWalletCredit();c.setRequestId(request);c.setActorId(admin.getId());c.setOwnerId(u.getId());c.setAmount(new BigDecimal("10000"));c.setBalanceAfter(new BigDecimal("20000"));c.setReason("Historical reconciliation fixture");c.setOrderCode(code);c.setCreatedAt(real);credits.saveAndFlush(c);
    entries.saveAndFlush(WalletEntry.builder().ownerId(u.getId()).amount(c.getAmount()).balanceAfter(c.getBalanceAfter())
     .kind(linked?"TOPUP":"ADMIN_CREDIT").dedupeKey(linked?"TOPUP:"+code:"ADMIN_CREDIT:"+request)
     .description("Historical fixture").occurredAt(real).build());
   }
  });
  var untouched=orders.saveAndFlush(WalletTopUp.builder().ownerId(u.getId()).requestId(UUID.randomUUID()).amount(new BigDecimal("5000"))
   .status("PENDING").createdAt(real).build());
  long logsBefore=audit.count();backfill.run(null);
  assertEquals(3,orders.count());assertEquals(2,entries.count());assertEquals(logsBefore,audit.count());
  var dates=new HashMap<UUID,Instant>();
  for(var e:entries.findAll()){
   assertEquals("TOPUP",e.getKind());assertEquals(real,e.getOriginalOccurredAt());dates.put(e.getId(),e.getOccurredAt());
   assertEquals(0,new BigDecimal("20000").compareTo(e.getBalanceAfter()));
  }
  for(var c:credits.findAll()){
   assertEquals(real,c.getCreatedAt());assertEquals(admin.getId(),c.getActorId());assertEquals("Historical reconciliation fixture",c.getReason());
   var order=c.getOrderCode()==null?orders.findByOwnerIdAndRequestId(c.getOwnerId(),c.getRequestId()).orElseThrow():orders.findById(c.getOrderCode()).orElseThrow();
   assertEquals(real,order.getOriginalCreditedAt());
   if(c.getOrderCode()!=null)wallet.settle(c.getOrderCode(),"fixture-link",c.getAmount(),"PAID");
  }
  backfill.run(null);
  for(var e:entries.findAll())assertEquals(dates.get(e.getId()),e.getOccurredAt());
  assertEquals(0,new BigDecimal("20000").compareTo(users.findById(u.getId()).orElseThrow().getWalletBalance()));
  assertEquals(2,entries.count());assertEquals(3,orders.count());
  assertEquals("PENDING",orders.findById(untouched.getOrderCode()).orElseThrow().getStatus());
  assertEquals(real,orders.findById(untouched.getOrderCode()).orElseThrow().getCreatedAt());
 }
 @Test void linkedPayosCorrectionsReuseTheOrderAndConflictingRequestsRollBack(){
  var u=account("Linked fixture",UserRole.USER,UserMode.CONSUMER);
  var pending=orders.saveAndFlush(WalletTopUp.builder().ownerId(u.getId()).requestId(UUID.randomUUID())
   .amount(new BigDecimal("10000")).status("PENDING").createdAt(Instant.now()).paymentLinkId("linked-fixture").build());
  var request=new AdminWalletService.Credit(UUID.randomUUID(),pending.getAmount(),"Reconcile bank transfer fixture",pending.getOrderCode(),null);
  adminWallet.credit(admin.getId(),u.getId(),request);adminWallet.credit(admin.getId(),u.getId(),request);
  wallet.settle(pending.getOrderCode(),"linked-fixture",pending.getAmount(),"PAID");
  assertEquals(1,orders.count());assertEquals(1,entries.count());
  assertEquals(0,new BigDecimal("10000").compareTo(users.findById(u.getId()).orElseThrow().getWalletBalance()));
  var credited=orders.findById(pending.getOrderCode()).orElseThrow();
  assertEquals("PAID",credited.getStatus());assertEquals(credited.getCreditedAt(),entries.findAll().getFirst().getOccurredAt());
  // A reused user top-up request ID cannot silently merge a new ADMIN credit into that order.
  var collision=new AdminWalletService.Credit(pending.getRequestId(),pending.getAmount(),request.reason(),null,null);
  assertThrows(IllegalStateException.class,()->adminWallet.credit(admin.getId(),u.getId(),collision));
  assertEquals(1,credits.count());assertEquals(1,orders.count());assertEquals(1,entries.count());
  assertEquals(0,new BigDecimal("10000").compareTo(users.findById(u.getId()).orElseThrow().getWalletBalance()));
 }
 @Test void ledgerFiltersMatchingRolesEvenAfterModeChangesAndPaginatesTopups()throws Exception{
  String tag="role-filter-"+UUID.randomUUID();
  var consumer=account(tag+" consumer",UserRole.USER,UserMode.PROVIDER);
  var provider=account(tag+" provider",UserRole.USER,UserMode.CONSUMER);
  tx.executeWithoutResult(s->{
   var category=categories.saveAndFlush(JobCategory.builder().code(UUID.randomUUID().toString()).name("Fixture").icon("work").build());
   var job=jobs.saveAndFlush(JobPost.builder().owner(consumer).category(category).title("Role fixture").description("Fixture job")
    .scheduledDate(LocalDate.of(2027,1,1)).startTime(LocalTime.NOON).location("Test").budgetAmount(BigDecimal.TEN).budgetType(BudgetType.FIXED).requiredWorkers(1).status(JobStatus.PUBLISHED).build());
   var interest=interests.saveAndFlush(JobInterest.builder().applicant(provider).jobPost(job).level(InterestLevel.INTERESTED).status(InterestStatus.ACCEPTED).build());
   var match=matches.saveAndFlush(JobMatch.builder().consumer(consumer).provider(provider).jobPost(job).jobInterest(interest).status(MatchStatus.COMPLETED).matchedAt(Instant.now()).build());
   for(var person:List.of(consumer,provider))for(var kind:List.of("CONNECTION_FEE","REFUND"))
    entries.save(WalletEntry.builder().ownerId(person.getId()).amount(kind.equals("REFUND")?BigDecimal.TEN:BigDecimal.TEN.negate())
     .balanceAfter(BigDecimal.TEN).kind(kind).dedupeKey((kind.equals("REFUND")?"REFUND:":"CONNECT:")+match.getId()+":"+person.getId()).description("Fixture").occurredAt(Instant.now()).build());
   for(int i=0;i<6;i++)entries.save(WalletEntry.builder().ownerId(provider.getId()).amount(BigDecimal.TEN).balanceAfter(BigDecimal.TEN)
    .kind("TOPUP").dedupeKey("role-fixture-"+UUID.randomUUID()).description("Fixture").occurredAt(Instant.now()).build());
  });
  for(var mode:List.of("CONSUMER","PROVIDER")){
   var response=get("/admin/ledger?state="+mode+"&search="+tag+"&size=5",adminToken);assertEquals(200,response.statusCode(),response.body());
   var data=json.readTree(response.body()).path("result");assertEquals(mode.equals("CONSUMER")?8:2,data.path("totalElements").asInt());
   for(var row:data.path("content")){
    String expected=row.path("kind").asString().equals("TOPUP")?provider.getId().toString():(mode.equals("CONSUMER")?consumer:provider).getId().toString();
    assertEquals(expected,row.path("ownerId").asString());
   }
  }
  assertEquals(3,json.readTree(get("/admin/ledger?state=CONSUMER&search="+tag+"&size=5&page=1",adminToken).body()).path("result").path("content").size());
  assertEquals(0,json.readTree(get("/admin/ledger?state=PROVIDER&search=absent-fixture",adminToken).body()).path("result").path("totalElements").asInt());
 }
}
