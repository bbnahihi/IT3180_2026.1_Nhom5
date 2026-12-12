package com.bluemoon.ui;

import com.bluemoon.service.ApartmentService;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.AuthService;
import com.bluemoon.service.BankReconciliationService;
import com.bluemoon.service.BillingService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.ContributionService;
import com.bluemoon.service.DashboardService;
import com.bluemoon.service.ExpenseService;
import com.bluemoon.service.FeeService;
import com.bluemoon.service.MonthlyFinanceReportService;
import com.bluemoon.service.ResidentService;
import com.bluemoon.service.ResidentRequestService;
import com.bluemoon.service.ResidentNoticeService;
import com.bluemoon.service.ResidenceChangeService;
import com.bluemoon.service.TransferService;
import com.bluemoon.service.VehicleService;
import com.bluemoon.service.UtilityService;

record AppServices(com.bluemoon.config.Database database, AuthService auth, AccountService accounts, ApartmentService apartments,
                   ResidentService residents, FeeService fees,
                   BillingService billing, CollectionService collections,
                   ContributionService contributions, DashboardService dashboard,
                   VehicleService vehicles, UtilityService utilities,
                   ResidentRequestService residentRequests, ResidenceChangeService residenceChanges,
                   ExpenseService expenses, MonthlyFinanceReportService reports,
                   TransferService transfers, BankReconciliationService bankReconciliation,
                   ResidentNoticeService notices) {}
