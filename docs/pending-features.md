# Features to build next

The features still to build. **The order to build them in is decision log D-044 (19/12/2026), with clinics moved after staff invitations by D-049**, which replaced the order agreed on 31/10/2026 (D-002); the numbers below are kept because other documents refer to them. Where this list says "hardware key", read "security key used as a passkey" (D-016). Joining by invitation, the installer-created operator and the three MFA methods are described in the PRD, F1 and F2.

This starts where the code stops: the facility tables and the tenancy hook exist, and nothing a person can use exists yet. D-044 says which items can wait.

**Getting the first person in**

1. On a brand-new server, the person installing e-Reach types the platform operator's name, username, password and PIN, scans a QR code with an authenticator app, and becomes the first operator. This step only works when no operator exists yet.
2. A staff member signs in with their username and password. If either is wrong, they see one general error message that doesn't say which was wrong.
3. When someone keeps getting the password wrong on one PC, each further try from that PC waits longer. The account itself is never locked, so the real owner can still sign in from another PC.
4. A user whose role needs MFA (two-step sign-in) sets it up by scanning a QR code, and from then on types the six-digit code from their phone after their password. Each code works only once.
5. A user who was given a hardware key by the hospital can tap it instead of typing a code.
6. A user stuck in a slowdown on their own PC can still get in by entering their password and their MFA code together. When they do, the facility admin is alerted.
7. A user signs out, and their session is ended on the server, not just in the browser.
8. An existing operator adds another operator, who then sets their own password, PIN and MFA.

**Setting up a hospital**

9. The operator creates a hospital's record: its name, type, state, LGA, registry codes, address, phone and the prefix used in its hospital numbers.
10. The facility admin adds the hospital's clinics, such as GOPD or Paediatrics, each with a short code.
11. The facility admin turns off a clinic that is no longer used. The system refuses while the clinic still has patients in it.
12. The facility admin changes the hospital's settings, such as whether lab tests must be paid for first or how many idle minutes lock the screen. Every change is recorded with its old and new value.
13. The operator deactivates a hospital, which stops anyone signing in there while keeping all its data.

**Bringing staff in**

14. The operator or facility admin invites a person to the hospital with their roles, department and start and end dates. For a doctor, nurse, pharmacist or lab scientist, they also record the licence details. The system produces a one-time joining code, and sends it by email when the internet is up.
15. The invited person enters the code or opens the link, chooses a username and password, and sets a 4 to 6 digit PIN. If they are an admin, they set up MFA straight away.
16. A clinician who joined without MFA is reminded to set it up. After 30 days they can't get past a sign-in slowdown until they do.
17. Someone who already works at another facility on the same server enters a joining code from the facility switcher, confirms with their PIN, and the new facility appears in their list.
18. A user who works at more than one facility picks which one to work in after signing in. They can switch later without signing out, and the top bar always shows which facility they're in.
19. When a user switched facility in another tab, a save from the old tab is refused with a message, so nothing is saved into the wrong hospital.
20. The facility admin looks up their staff by name or username and sees each person's roles and status.
21. The facility admin gives a staff member a new role or takes one away, and a removed role stops working on that person's very next action.
22. The facility admin suspends or ends a staff member's time at the hospital, and that person can no longer choose it.
23. The facility admin resets a staff member's MFA when their phone is lost, which means a new QR scan, or cancels a lost hardware key.
24. The facility admin re-sends or cancels an invitation that hasn't been used.
25. Any user changes their own password or PIN.

**Keeping a shared PC safe**

26. After 10 idle minutes the screen locks, and the same person unlocks it with their PIN.
27. Three wrong PINs end the session, and the person must sign in fully.
28. If a different person signs in on a locked screen, the first person's session ends.
29. After 12 hours, everyone must sign in fully again, even if they kept unlocking with their PIN.

**Keeping a record of who did what**

30. The system records every sign-in, change and refused action: who did it, when, to which record, and why it was allowed or refused.
31. The data protection lead searches that record by patient, by staff member or by date.
32. Every minute, the system locks recent records together with a fingerprint, so a later change to any of them would be detectable.
33. The data protection lead runs a check, which also runs every night, to prove nothing in the record has been changed.

**Patients arriving**

34. The facility admin sets the hospital's prices, such as the card fee, each clinic's consultation fee, and lab and drug prices. A new price applies only from the day it starts.
35. The records officer at the front desk types a phone number, hospital number or name into one search box and finds the patient in seconds.
36. The records officer registers a new patient. If someone similar already exists, the system shows the possible matches side by side. The officer either opens the existing patient or confirms it's a different person with a reason, and then gets the new hospital number to write on the card.
37. The records officer registers an unconscious or unidentified patient under a temporary name and estimated age.
38. The records officer corrects a patient's details. If someone else changed them first, the system says so instead of silently overwriting.
39. The records officer adds a patient's NIN or old paper-folder number, so the patient can be found by it later.
40. The records officer reads a short consent script and records whether the patient agrees to each item. A later withdrawal is recorded as a new decision that applies immediately.

**The visit**

41. The records officer opens a visit for a patient at a clinic as new, follow-up or emergency, and paying by cash. The card fee and consultation fee are added to the patient's bill automatically.
42. The nurse sees the triage queue for their clinic, with emergencies always at the top.
43. The nurse records vitals. Impossible values are refused, unusual but possible ones need a confirmation, and worrying ones are highlighted for adults.
44. The nurse sets the patient's priority and sends them to the clinic's doctor queue or to a named doctor, and that doctor is then allowed to see the patient's record.
45. The doctor sees their queue, sickest first, then in order of arrival.
46. A nurse or doctor hands a patient over to another doctor, and the first doctor's access ends.
47. The records officer marks a visit as left without being seen, or cancelled, with a reason.
48. Every morning, staff see a list of yesterday's visits that were never closed.

**Seeing a patient they aren't assigned to**

49. In an emergency, a doctor or nurse opens a patient they aren't assigned to by stating a reason. They get 60 minutes of access within their own job's limits, and everything they do is marked.
50. The data protection lead reviews each of these emergency openings within 7 days.
51. The facility admin sets a cover rota, so a doctor covering a clinic can see that clinic's patients for the rota period.

**Consultation**

52. The doctor opens the next patient. Without clicking anything they see allergies, current medicines, today's vitals and recent lab results, with anything new or abnormal in bold.
53. The doctor types the complaint, history, examination, assessment and plan, and the notes save themselves every few seconds, so a power cut loses almost nothing.
54. The doctor adds diagnoses by typing a few letters and picking from the official disease list, with the hospital's most common ones first.
55. The doctor or nurse records an allergy, which then stays with the patient for every future visit.
56. The doctor signs the consultation, which needs at least one diagnosis. After that it can't be changed.
57. The doctor adds a dated, signed correction under a signed consultation instead of editing it.
58. The doctor closes the visit with an outcome such as discharged, follow-up, referred or admission requested, or leaves it waiting for same-day results.

**Paying**

59. The cashier finds the patient, sees what is unpaid for the visit, takes cash, POS or a transfer, and prints a numbered receipt.
60. The cashier reprints a receipt, and it keeps its original number.
61. The medical director waives a patient's share of a charge with a reason.
62. The accounts officer cancels a payment taken by mistake, on the same day and with a reason. The original stays on record.
63. At the end of a shift, the cashier runs their cash-up, sees totals by payment method, and closes it, which locks those payments.
64. The accounts officer reviews and closes any cashier's cash-up.
65. The accounts officer approves a refund, or a credit for a future visit, when a patient paid for something they didn't receive.
66. The accounts officer fixes a mistake found after a cash-up closed, by adding a correction to the next open one.

**Lab**

67. The doctor orders lab tests from the consultation screen, and each test is added to the bill automatically.
68. The lab scientist sees their worklist, showing which tests are paid or covered and ready to collect.
69. The lab scientist records that a specimen was taken.
70. The lab scientist enters the results, and values outside the normal range are flagged low or high automatically.
71. A qualified medical laboratory scientist verifies the results, and only verified results reach the doctor.
72. The doctor sees new results in bold until they mark them as seen.
73. The system escalates an abnormal result nobody has acknowledged within 24 hours.
74. The lab scientist corrects a verified result by adding a new one. The doctor sees both, with the old one crossed out.
75. The lab scientist cancels a test that was never collected, with a reason.

**Prescribing**

76. The facility admin manages the hospital's drug list: which drugs it stocks or allows, and their reorder levels.
77. The doctor types part of a drug name, picks it, fills in the dose, how often and for how long, and the quantity is suggested for them.
78. The doctor is warned when a drug clashes with an allergy, and must give a reason to keep it. They are also warned when the patient is already on the same drug.
79. The doctor signs the prescription, and it appears in the pharmacy queue.
80. The doctor changes a signed prescription by creating a new version, or cancels an item that hasn't been dispensed.

**Pharmacy**

81. The pharmacist records a delivery: drug, batch, expiry date, quantity, cost and supplier.
82. The pharmacist opens a prescription, sees the stock, and marks what the hospital will supply, which adds those drugs to the bill.
83. Once an item is paid or covered, the pharmacist dispenses it. The system suggests the batch that expires soonest, and partial dispensing is allowed when stock is short.
84. When a patient won't come back for the rest of a partly dispensed item, the pharmacist closes it, and what was paid for the rest becomes a refund or credit.
85. A pharmacist records a stock correction, damage or expiry write-off with a reason.
86. The pharmacist sees which drugs are running low and which batches expire within 90 days.
87. Every night, the system recounts stock from its history and reports any figure that doesn't match.

**Insurance and claims**

88. The insurance officer records a patient's insurance from their card and notes how and when they checked it was valid.
89. The facility admin enters what each insurer pays the hospital for each service, from a start date.
90. The records officer opens a visit paid by insurance, and every charge is split automatically into what the patient pays and what the insurer owes.
91. The insurance officer enters an approval code from the insurer for services that need one, or switches a line to cash when the patient chooses to pay.
92. The insurance officer confirms the patient agrees to their claim details being shared with that insurer.
93. When the visit closes, a draft claim is made automatically. The insurance officer fixes anything it flags and marks it ready.
94. The insurance officer exports all ready claims for an insurer as one file to upload on the insurer's website.
95. The insurance officer records when a claim was submitted, the insurer's answer for each line, and the payment received.
96. For services an insurer pays for in a fixed amount up front, the system records what was used without making a claim.
97. The facility admin sets how each insurer's claim file is laid out.

**Stricter access rules**

98. A record marked sensitive can be opened only by a doctor, even one with a reason to see the patient.
99. Billing and other non-clinical screens never show consultation notes, even to people who can see the patient.
100. Downloading more than 100 rows of patient data needs the data protection lead's approval.
101. When someone opens an unusual number of patients in a short time, the system asks them to re-enter their password before continuing.

**Reports**

102. The medical director and records staff read the daily OPD register: one line per visit with diagnoses and outcome.
103. The medical director reads attendance by clinic, sex and age group, and the top 20 diagnoses, for any date range.
104. The medical director and accounts officer read the revenue summary, including waivers and voided payments.
105. The insurance officer and medical director read the claims summary: claimed, approved and paid, per insurer.
106. The pharmacist reads the stock report, and the data protection lead reads the emergency-access log.
107. Any report can be downloaded as a spreadsheet file.

**Running the server**

108. The system backs up the database to the second disk all day, and copies the backup to the central platform whenever the internet is up.
109. Every 5 minutes when online, the system sends the central platform a health report: version, disk space, last backup and latest record fingerprint.
110. The operator sees each hospital's server health, backups and fingerprints on the platform console, without ever seeing patient data.
111. The facility admin installs a new release when ready. The system backs up first, upgrades, and lets staff back in only after a self-check passes.