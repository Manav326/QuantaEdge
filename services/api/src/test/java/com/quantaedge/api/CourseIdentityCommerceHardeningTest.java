package com.quantaedge.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CourseIdentityCommerceHardeningTest {
  @Autowired private JdbcTemplate jdbc;

  @Test
  @Transactional
  void v221AllowsRemainderOnlyRevenueShareAndMultiChildParentPurchases() {
    Long tenantId = jdbc.queryForObject("""
      select id from institution_tenant where tenant_code='QUANTA-EDGE' and status='ACTIVE'
      """, Long.class);
    Long parentId = jdbc.queryForObject("""
      insert into user_account(public_id,mobile_e164,display_name,role,active)
      values (?,'+919900001122','Test Parent','PARENT',true)
      returning id
      """, Long.class, UUID.randomUUID());
    Long child1 = jdbc.queryForObject("""
      insert into student(public_id,display_name,class_code,board,language,environment,active)
      values (?,'Child One','6','Bihar Board','hi','PRODUCTION',true)
      returning id
      """, Long.class, UUID.randomUUID());
    Long child2 = jdbc.queryForObject("""
      insert into student(public_id,display_name,class_code,board,language,environment,active)
      values (?,'Child Two','6','Bihar Board','hi','PRODUCTION',true)
      returning id
      """, Long.class, UUID.randomUUID());

    List<Map<String, Object>> publishedOffers = jdbc.queryForList("""
      select o.id as offer_id, o.course_id, p.course_identity_id
      from institution_marketplace_offer o
      join curriculum_program p on p.id=o.course_id
      where o.institution_id=? and o.status='PUBLISHED' and p.course_identity_id is not null
      limit 1
      """, tenantId);
    if (publishedOffers.isEmpty()) {
      return;
    }
    long offerId = ((Number) publishedOffers.getFirst().get("offer_id")).longValue();
    long courseId = ((Number) publishedOffers.getFirst().get("course_id")).longValue();
    long identityId = ((Number) publishedOffers.getFirst().get("course_identity_id")).longValue();

    Long taxProfileId = jdbc.queryForObject("""
      select id from course_tax_profile where active=true order by id limit 1
      """, Long.class);
    Long policyId = jdbc.queryForObject("""
      select id from revenue_share_policy order by id limit 1
      """, Long.class);
    if (taxProfileId == null || policyId == null) {
      return;
    }

    String taxSnap = String.format(
        "{\"customerPayablePaise\":10000,\"listedPricePaise\":10000,\"taxProfileId\":%d,\"taxableValuePaise\":8475,\"outputTaxPaise\":1525,\"discountPaise\":0,\"discountOfferId\":0,\"discountCode\":null}",
        taxProfileId);
    String remainderOnlyShareSnap = String.format("{\"policyId\":%d,\"recipients\":[]}", policyId);
    String discountSnap = "{\"discountPaise\":0,\"discountType\":\"NONE\"}";
    String buyerSnap = "{\"legalName\":\"Test Parent\"}";

    Long order1 = jdbc.queryForObject("""
      insert into course_payment_order(
        student_id,target_student_id,purchaser_user_id,recipient_type,institution_id,institution_offer_id,
        course_id,course_identity_id,identity_contract_version,offer_price_paise,listed_price_paise,
        currency,status,client_request_key,receipt,tax_profile_id,taxable_value_paise,output_tax_paise,
        tax_calculation_snapshot,revenue_share_policy_id,revenue_share_policy_snapshot,
        discount_amount_paise,discount_snapshot,buyer_snapshot
      ) values (?,?,?,'CHILD',?,?,?, ?,1,10000,10000,'INR','PENDING',?,?,?,8475,1525,?::jsonb,?,?::jsonb,0,?::jsonb,?::jsonb)
      returning id
      """, Long.class, child1, child1, parentId, tenantId, offerId, courseId, identityId,
        "req-c1-" + UUID.randomUUID(), "rcpt1-" + UUID.randomUUID().toString().substring(0, 8),
        taxProfileId, taxSnap, policyId, remainderOnlyShareSnap, discountSnap, buyerSnap);

    Long order2 = jdbc.queryForObject("""
      insert into course_payment_order(
        student_id,target_student_id,purchaser_user_id,recipient_type,institution_id,institution_offer_id,
        course_id,course_identity_id,identity_contract_version,offer_price_paise,listed_price_paise,
        currency,status,client_request_key,receipt,tax_profile_id,taxable_value_paise,output_tax_paise,
        tax_calculation_snapshot,revenue_share_policy_id,revenue_share_policy_snapshot,
        discount_amount_paise,discount_snapshot,buyer_snapshot
      ) values (?,?,?,'CHILD',?,?,?, ?,1,10000,10000,'INR','PENDING',?,?,?,8475,1525,?::jsonb,?,?::jsonb,0,?::jsonb,?::jsonb)
      returning id
      """, Long.class, child2, child2, parentId, tenantId, offerId, courseId, identityId,
        "req-c2-" + UUID.randomUUID(), "rcpt2-" + UUID.randomUUID().toString().substring(0, 8),
        taxProfileId, taxSnap, policyId, remainderOnlyShareSnap, discountSnap, buyerSnap);

    jdbc.update("""
      insert into course_purchase(
        student_id,course_id,order_id,provider_payment_id,amount_paise,currency,purchaser_user_id,
        institution_id,institution_offer_id,course_identity_id,identity_contract_version
      ) values (?,?,?,'pay_c1',10000,'INR',?,?,?,?,1)
      """, child1, courseId, order1, parentId, tenantId, offerId, identityId);

    jdbc.update("""
      insert into course_purchase(
        student_id,course_id,order_id,provider_payment_id,amount_paise,currency,purchaser_user_id,
        institution_id,institution_offer_id,course_identity_id,identity_contract_version
      ) values (?,?,?,'pay_c2',10000,'INR',?,?,?,?,1)
      """, child2, courseId, order2, parentId, tenantId, offerId, identityId);

    Integer count = jdbc.queryForObject("""
      select count(*) from course_purchase
      where institution_id=? and purchaser_user_id=? and course_identity_id=?
      """, Integer.class, tenantId, parentId, identityId);
    assertEquals(2, count);
    assertTrue(order1 > 0 && order2 > 0);
  }
}
