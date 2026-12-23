package com.bluemoon.ui;

import com.bluemoon.config.DatabaseProvider;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.BankTransactionRepository;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.dao.ResidentNoticeRepository;
import com.bluemoon.dao.TransferRepository;
import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.recovery.RecoveryService;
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
import com.bluemoon.service.ResidentNoticeService;
import com.bluemoon.service.ResidentRequestService;
import com.bluemoon.service.ResidenceChangeService;
import com.bluemoon.service.TransferService;
import com.bluemoon.service.VehicleService;
import com.bluemoon.service.UtilityService;
import com.bluemoon.web.WebApp;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

public final class BlueMoonApplication extends Application {
    private Stage stage;
    private AppServices services;
    private AppTheme theme;
    private RecoveryService demoRecovery;
    private RecoveryClient recovery;
    private WebApp web;
    private java.util.concurrent.ScheduledExecutorService reminderScheduler;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        var database = DatabaseProvider.INSTANCE.getDatabase();
        if (Boolean.parseBoolean(System.getenv("BLUEMOON_DESKTOP_DEMO_OTP"))) {
            demoRecovery = RecoveryService.localDemo(database);
            recovery = RecoveryClient.localDemo(demoRecovery);
        } else {
            recovery = RecoveryClient.configured();
        }
        AppRepository repository = new AppRepository(database);
        ExpenseRepository expenseRepository = new ExpenseRepository(database);
        ExpenseService expenses = new ExpenseService(expenseRepository);
        services = new AppServices(database, new AuthService(repository), new AccountService(repository),
                new ApartmentService(repository), new ResidentService(repository),
                new FeeService(repository), new BillingService(repository),
                new CollectionService(repository), new ContributionService(repository),
                new DashboardService(repository), new VehicleService(repository), new UtilityService(repository),
                new ResidentRequestService(repository), new ResidenceChangeService(repository),
                expenses, new MonthlyFinanceReportService(repository, expenseRepository),
                new TransferService(new TransferRepository(database)),
                new BankReconciliationService(new BankTransactionRepository(database)),
                new ResidentNoticeService(new ResidentNoticeRepository(database)));
        stage.setTitle("BlueMoon | Quản lý thu phí");
        stage.getIcons().add(MoonMark.TILE);
        stage.setWidth(1280);
        stage.setHeight(820);
        stage.setMinWidth(1080);
        stage.setMinHeight(700);
        Scene scene = new Scene(new StackPane());
        theme = new AppTheme(scene);
        stage.setScene(scene);
        stage.show();
        connect();
    }

    private void connect() {
        setRoot(new ConnectionView("Đang kết nối cơ sở dữ liệu…", "", null));
        var database = services.database();
        AppRepository repository = new AppRepository(database);
        Task<Boolean> task = new Task<>() {
            @Override
            protected Boolean call() throws Exception {
                new DatabaseBootstrap(database).initialize();
                return repository.hasUsers();
            }
        };
        task.setOnSucceeded(event -> {
            if (Boolean.parseBoolean(System.getenv("BLUEMOON_WITH_WEB"))) {
                try {
                    startLocalWeb(); // WebApp already schedules reminders for this database.
                } catch (java.io.IOException failure) {
                    setRoot(new ConnectionView("Không mở được web cục bộ", failure.getMessage(), this::connect));
                    return;
                }
            } else {
                startReminderScheduler();
            }
            setRoot(task.getValue() ? new LoginView(services, recovery, this::openApp, theme.switchButton())
                    : new InitialAdminView(services.accounts(), this::openApp, theme.switchButton()));
        });
        task.setOnFailed(event -> setRoot(new ConnectionView("Kết nối cơ sở dữ liệu thất bại",
                "Kiểm tra dịch vụ cơ sở dữ liệu hoặc liên hệ người quản trị hệ thống.", this::connect)));
        Thread thread = new Thread(task, "bluemoon-database-bootstrap");
        thread.setDaemon(true);
        thread.start();
    }

    private void startLocalWeb() throws java.io.IOException {
        boolean demo = Boolean.parseBoolean(System.getenv("BLUEMOON_WEB_DEMO_OTP"));
        try {
            web = new WebApp(services.database(), 8091, demo);
        } catch (java.net.BindException busy) {
            web = new WebApp(services.database(), 0, demo);
        }
        String url = "http://127.0.0.1:" + web.start();
        System.out.println("BlueMoon Web: " + url);
        getHostServices().showDocument(url);
    }

    private void startReminderScheduler() {
        reminderScheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("bluemoon-reminders").factory());
        reminderScheduler.scheduleWithFixedDelay(() -> {
            try {
                services.notices().runScheduledReminders();
            } catch (java.sql.SQLException exception) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING,
                        "Lịch nhắc nợ chưa chạy được. BlueMoon sẽ thử lại.");
            }
        }, 0, 1, java.util.concurrent.TimeUnit.MINUTES);
    }

    @Override
    public void stop() {
        if (web != null) web.close();
        if (reminderScheduler != null) reminderScheduler.shutdownNow();
        if (demoRecovery != null) demoRecovery.close();
        if (theme != null) theme.close();
    }

    private void openApp(com.bluemoon.model.Domain.AppUser user) {
        setRoot(new MainShell(services, user, this::showLogin, theme.switchButton()));
    }

    private void showLogin() {
        setRoot(new LoginView(services, recovery, this::openApp, theme.switchButton()));
    }

    private void setRoot(javafx.scene.Parent root) {
        Platform.runLater(() -> stage.getScene().setRoot(root));
    }

    public static void main(String[] args) {
        launch(args);
    }
}
