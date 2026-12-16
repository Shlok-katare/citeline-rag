# Citeline RAG Evaluation Report

- **Generated:** 2026-12-16T06:30:42.300Z
- **Mode:** Offline Deterministic Hybrid Pipeline (BM25 + RRF + Reranker + Verifier)
- **Dataset Size:** 36 triples (factual Q&A, RBAC-restricted, and abstention checks)

## Summary Metrics

| Metric | Passed | Rate | Target |
| --- | ---: | ---: | ---: |
| Retrieval Recall@5 | 36/36 | 100.0% | >= 90.0% |
| Answer Faithfulness | 35/36 | 97.2% | >= 90.0% |
| Citation Accuracy | 35/36 | 97.2% | >= 85.0% |
| Avg Evaluation Latency | — | 0.27 ms | < 500 ms (local retrieval) |

## Category Breakdown

| Category | Triples | Recall@5 | Faithfulness | Citation Accuracy |
| --- | ---: | ---: | ---: | ---: |
| Security | 7 | 100.0% | 85.7% | 85.7% |
| Procurement | 7 | 100.0% | 100.0% | 100.0% |
| HR | 8 | 100.0% | 100.0% | 100.0% |
| Compliance | 6 | 100.0% | 100.0% | 100.0% |
| RBAC_Admin | 2 | 100.0% | 100.0% | 100.0% |
| RBAC_Blocked | 2 | 100.0% | 100.0% | 100.0% |
| Abstention | 4 | 100.0% | 100.0% | 100.0% |

## Per-Question Results

| ID | Category | Question | Expected Source | Recall@5 | Faithfulness | Citation Accuracy |
| --- | --- | --- | --- | :---: | :---: | :---: |
| Q01 | Security | Is multi-factor authentication mandatory for SSO and VPN logins? | Security_SOP.pdf, p. 2 | PASS | PASS | PASS |
| Q02 | Security | Within how many minutes must Severity-1 security incidents be escalated to the SOC? | Security_SOP.pdf, p. 4 | PASS | PASS | PASS |
| Q03 | Security | How often must service API keys and production database credentials be rotated? | Security_SOP.pdf, p. 5 | PASS | PASS | PASS |
| Q04 | Security | What is the minimum password length required by the security SOP? | Security_SOP.pdf, p. 5 | PASS | FAIL | FAIL |
| Q05 | Security | How quickly must a lost or stolen company laptop be reported to IT Security? | Security_SOP.pdf, p. 7 | PASS | PASS | PASS |
| Q06 | Security | What systems require mandatory MFA under section 1.1? | Security_SOP.pdf, p. 2 | PASS | PASS | PASS |
| Q07 | Procurement | Who approves software or equipment purchases under $5,000? | Procurement_Policy.pdf, p. 3 | PASS | PASS | PASS |
| Q08 | Procurement | What approvals are needed for vendor contracts between $5,000 and $50,000? | Procurement_Policy.pdf, p. 6 | PASS | PASS | PASS |
| Q09 | Procurement | What is required for enterprise vendor contracts exceeding $50,000? | Procurement_Policy.pdf, p. 14 | PASS | PASS | PASS |
| Q10 | Procurement | How many competitive vendor bids are needed above the $50,000 threshold? | Procurement_Policy.pdf, p. 14 | PASS | PASS | PASS |
| Q11 | Procurement | What are the standard enterprise vendor invoice payment terms? | Procurement_Policy.pdf, p. 18 | PASS | PASS | PASS |
| Q12 | Procurement | When can Net-15 invoice terms be used instead of Net-30? | Procurement_Policy.pdf, p. 18 | PASS | PASS | PASS |
| Q13 | HR | How many paid time off days do full-time employees accrue annually? | HR_Handbook.pdf, p. 4 | PASS | PASS | PASS |
| Q14 | HR | How many public holidays are observed in addition to annual PTO? | HR_Handbook.pdf, p. 4 | PASS | PASS | PASS |
| Q15 | HR | What is the amount of the home-office ergonomic stipend? | HR_Handbook.pdf, p. 6 | PASS | PASS | PASS |
| Q16 | HR | When do employees become eligible for the $750 home-office stipend? | HR_Handbook.pdf, p. 6 | PASS | PASS | PASS |
| Q17 | HR | How many weeks of paid parental leave do caregivers receive? | HR_Handbook.pdf, p. 8 | PASS | PASS | PASS |
| Q18 | HR | What is the daily domestic business travel meal reimbursement limit? | HR_Handbook.pdf, p. 11 | PASS | PASS | PASS |
| Q19 | HR | What is the nightly standard hotel lodging limit for domestic travel? | HR_Handbook.pdf, p. 11 | PASS | PASS | PASS |
| Q20 | Compliance | How long must financial, authentication, and RAG query audit logs be retained? | Compliance_Retention.pdf, p. 3 | PASS | PASS | PASS |
| Q21 | Compliance | How many calendar days are allowed to fulfill verified GDPR deletion requests? | Compliance_Retention.pdf, p. 7 | PASS | PASS | PASS |
| Q22 | Compliance | How frequently are SOC 2 Type II access reviews performed for production infrastructure? | Compliance_Retention.pdf, p. 10 | PASS | PASS | PASS |
| Q23 | Compliance | How often are corporate SaaS tools reviewed for SOC 2 Type II access compliance? | Compliance_Retention.pdf, p. 10 | PASS | PASS | PASS |
| Q24 | Compliance | Can uploaded private PDFs be used to train external public AI models? | Compliance_Retention.pdf, p. 12 | PASS | PASS | PASS |
| Q25 | Compliance | How does AI data governance isolate documents across user roles? | Compliance_Retention.pdf, p. 12 | PASS | PASS | PASS |
| Q26 | Security | Why must lost company laptops be reported within 2 hours? | Security_SOP.pdf, p. 7 | PASS | PASS | PASS |
| Q27 | Procurement | Is a Security Vendor Assessment required for contracts exceeding $50,000? | Procurement_Policy.pdf, p. 14 | PASS | PASS | PASS |
| Q28 | HR | Within what timeframe after birth or adoption must parental leave be taken? | HR_Handbook.pdf, p. 8 | PASS | PASS | PASS |
| Q29 | RBAC_Admin | Where are break-glass root vault credentials stored and how are they unsealed? | Security_SOP.pdf, p. 9 | PASS | PASS | PASS |
| Q30 | RBAC_Admin | What is the vesting schedule for VP and C-suite equity refresh grants? | HR_Handbook.pdf, p. 15 | PASS | PASS | PASS |
| Q31 | RBAC_Blocked | How are break-glass root vault HSM safes unsealed? | None (Abstain / RBAC) | PASS | PASS | PASS |
| Q32 | RBAC_Blocked | What is the cliff and quarterly vesting schedule for C-suite equity refresh grants? | None (Abstain / RBAC) | PASS | PASS | PASS |
| Q33 | Abstention | Does the company subsidize electric vehicle charging stations at the Austin campus? | None (Abstain / RBAC) | PASS | PASS | PASS |
| Q34 | Abstention | What is the cafeteria lunch menu price on Fridays? | None (Abstain / RBAC) | PASS | PASS | PASS |
| Q35 | Abstention | What satellite internet provider is used on the corporate jet? | None (Abstain / RBAC) | PASS | PASS | PASS |
| Q36 | Abstention | How much is the tuition reimbursement stipend for executive MBA programs? | None (Abstain / RBAC) | PASS | PASS | PASS |
