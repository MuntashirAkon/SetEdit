package io.github.muntashirakon.setedit;

import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import org.json.JSONException;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.muntashirakon.setedit.adapters.AbsRecyclerAdapter;
import io.github.muntashirakon.setedit.adapters.AdapterProvider;
import io.github.muntashirakon.setedit.adapters.SettingsRecyclerAdapter;
import io.github.muntashirakon.setedit.boot.ActionItem;
import io.github.muntashirakon.setedit.boot.BootUtils;
import io.github.muntashirakon.setedit.shortcut.ShortcutUtils;
import io.github.muntashirakon.setedit.utils.ActionResult;
import io.github.muntashirakon.util.UiUtils;
import me.zhanghai.android.fastscroll.FastScrollerBuilder;
import rikka.shizuku.Shizuku;

public class EditorActivity extends AppCompatActivity implements SearchView.OnQueryTextListener {
    private static final String SELECTED_TABLE = "SELECTED_TABLE";
    private static final String SELECTED_PAGE = "SELECTED_PAGE";

    @NonNull
    private final AdapterProvider adapterProvider = new AdapterProvider(this);

    @Nullable
    private SearchView searchView;
    private ExtendedFloatingActionButton addNewItem;
    private AbsRecyclerAdapter adapter;
    private RecyclerView listView;
    private SharedPreferences preferences;
    private TextView accessStatusDetail;
    private View emptyState;
    private TextView emptyStateTitle;
    private TextView emptyStateMessage;
    private String currentQuery = "";
    private boolean onboardingInProgress;
    private boolean adbSetupPending;
    @Nullable
    private AlertDialog adbDialog;
    private int selectedTable;
    private int selectedPage;
    private ChipGroup tableTabs;
    private io.github.muntashirakon.widget.SwipeViewFlipper pageFlipper;
    private BottomNavigationView bottomNavigation;
    private EditText terminalCommand;
    private TextView terminalOutput;
    private TextView terminalResultStatus;
    private MaterialButton terminalExecute;
    private RadioGroup themeOptions;
    private TextView settingsAccessDetail;
    private TextView updateStatus;
    private MaterialButton checkUpdatesButton;
    private final ExecutorService terminalExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();
    private boolean updateCheckStarted;
    @Nullable
    private Timer refreshTimer;
    private final Shizuku.OnRequestPermissionResultListener shizukuPermissionListener =
            (requestCode, grantResult) -> {
                if (requestCode != PrivilegeUtils.SHIZUKU_PERMISSION_REQUEST_CODE) return;
                if (grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    boolean granted = PrivilegeUtils.grantSecureSettingsWithShizuku(this);
                    if (granted) {
                        completeAccessSetup(PrivilegeUtils.ACCESS_MODE_SHIZUKU, onboardingInProgress);
                    } else {
                        Toast.makeText(this, R.string.access_shizuku_failed, Toast.LENGTH_SHORT).show();
                    }
                } else {
                    Toast.makeText(this, R.string.access_permission_denied, Toast.LENGTH_SHORT).show();
                }
                onboardingInProgress = false;
                updateAccessStatus();
            };

    private final ActivityResultLauncher<String> post21SaveLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"),
            uri -> {
                if (uri == null) return;
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) throw new IOException();
                    saveAsJson(os);
                    Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
                } catch (Throwable th) {
                    th.printStackTrace();
                    Toast.makeText(this, R.string.failed, Toast.LENGTH_SHORT).show();
                }
            });

    private void displayOneTimeWarningDialog() {
        final SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        boolean hasWarned = preferences.getBoolean("has_warned", false);
        if (hasWarned) return;
        new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.startup_warning)
                .setNegativeButton(R.string.close, null)
                .show();
        preferences.edit().putBoolean("has_warned", true).apply();
    }

    private void displayWelcomeIfNeeded() {
        if (preferences.getBoolean("onboarding_completed", false)) {
            displayOneTimeWarningDialog();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.welcome_title)
                .setMessage(R.string.welcome_message)
                .setPositiveButton(R.string.next, (dialog, which) -> showPermissionModeDialog(true))
                .setNegativeButton(R.string.set_up_later, (dialog, which) -> postStartupWarning())
                .show();
    }

    private void postStartupWarning() {
        getWindow().getDecorView().post(this::displayOneTimeWarningDialog);
    }

    public void addNewItemDialog() {
        View editorDialogView = getLayoutInflater().inflate(R.layout.dialog_new, null);
        EditText keyNameView = editorDialogView.findViewById(R.id.txtName);
        EditText keyValueView = editorDialogView.findViewById(R.id.txtValue);
        MaterialCheckBox performOnReboot = editorDialogView.findViewById(R.id.checkbox);
        MaterialCheckBox performViaShortcut = editorDialogView.findViewById(R.id.checkbox_2);
        if (adapter.canSetOnReboot()) {
            performOnReboot.setVisibility(View.VISIBLE);
        } else performOnReboot.setVisibility(View.GONE);
        if (adapter.canCreateShortcut()) {
            performViaShortcut.setVisibility(View.VISIBLE);
        } else performViaShortcut.setVisibility(View.GONE);
        keyNameView.requestFocus();
        new MaterialAlertDialogBuilder(this)
                .setView(editorDialogView)
                .setTitle(R.string.new_item)
                .setPositiveButton(R.string.save, ((dialog, which) -> {
                    Editable keyName = keyNameView.getText();
                    Editable keyValue = keyValueView.getText();
                    if (TextUtils.isEmpty(keyName) || keyValue == null) return;
                    adapter.create(keyName.toString(), keyValue.toString());
                    if (adapter.canSetOnReboot() && performOnReboot.isChecked()) {
                        ActionItem actionItem = new ActionItem(ActionResult.TYPE_CREATE, EditorUtils.toTableType(adapter.getListType()), keyName.toString(), keyValue.toString());
                        BootUtils.add(this, actionItem);
                    }
                    if (adapter.canCreateShortcut() && performViaShortcut.isChecked()) {
                        ActionItem actionItem = new ActionItem(ActionResult.TYPE_CREATE, EditorUtils.toTableType(adapter.getListType()), keyName.toString(), keyValue.toString());
                        ShortcutUtils.displayShortcutTypeChooserDialog(this, actionItem);
                    }
                }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void onCreate(Bundle bundle) {
        preferences = getSharedPreferences("prefs", MODE_PRIVATE);
        int mode = preferences.getInt("theme", AppCompatDelegate.getDefaultNightMode());
        AppCompatDelegate.setDefaultNightMode(mode);
        super.onCreate(bundle);
        setContentView(R.layout.activity_editor);
        setSupportActionBar(findViewById(R.id.toolbar));
        // List view
        listView = findViewById(R.id.recycler_view);
        listView.setLayoutManager(new LinearLayoutManager(this));
        new FastScrollerBuilder(listView).useMd2Style().build();
        tableTabs = findViewById(R.id.table_tabs);
        emptyState = findViewById(R.id.empty_state);
        emptyStateTitle = findViewById(R.id.empty_state_title);
        emptyStateMessage = findViewById(R.id.empty_state_message);
        pageFlipper = findViewById(R.id.page_flipper);
        pageFlipper.setHorizontalSwipeExclusion(findViewById(R.id.table_tabs_scroll));
        UiUtils.applyWindowInsetsAsMargin(pageFlipper, true, false);
        bottomNavigation = findViewById(R.id.bottom_navigation);
        UiUtils.applyWindowInsetsAsMargin(bottomNavigation, true, false);
        terminalCommand = findViewById(R.id.terminal_command);
        terminalOutput = findViewById(R.id.terminal_output);
        terminalResultStatus = findViewById(R.id.terminal_result_status);
        terminalExecute = findViewById(R.id.terminal_execute);
        themeOptions = findViewById(R.id.theme_options);
        settingsAccessDetail = findViewById(R.id.settings_access_detail);
        updateStatus = findViewById(R.id.update_status);
        checkUpdatesButton = findViewById(R.id.check_updates);
        ((TextView) findViewById(R.id.settings_version))
                .setText(getString(R.string.version_format, BuildConfig.VERSION_NAME));
        findViewById(R.id.github_link).setOnClickListener(v ->
                openExternalLink("https://github.com/Albaniel7th/SetEdit-Next"));
        findViewById(R.id.support_link).setOnClickListener(v ->
                openExternalLink("https://github.com/Albaniel7th/SetEdit-Next/issues/new"));
        checkUpdatesButton.setOnClickListener(v -> checkForUpdates(true));
        selectedTable = bundle == null
                ? preferences.getInt(SELECTED_TABLE, TableTypeInt.TABLE_SYSTEM)
                : bundle.getInt(SELECTED_TABLE, TableTypeInt.TABLE_SYSTEM);
        selectedPage = bundle == null ? 0 : bundle.getInt(SELECTED_PAGE, 0);
        setupTableTabs();
        setupSettingsPage();
        terminalExecute.setOnClickListener(v -> runTerminalCommand());
        // Add efab
        addNewItem = findViewById(R.id.efab);
        addNewItem.setOnClickListener(v -> {
            if (adapter instanceof SettingsRecyclerAdapter) {
                Boolean isGranted = EditorUtils.checkSettingsPermission(this, ((SettingsRecyclerAdapter) adapter).getSettingsType());
                if (isGranted == null) return;
                if (isGranted) {
                    addNewItemDialog();
                } else {
                    EditorUtils.displayGrantPermissionMessage(this);
                }
            }
        });
        setupMainNavigation();
        accessStatusDetail = findViewById(R.id.access_status_detail);
        findViewById(R.id.access_status_card).setOnClickListener(v -> displayAccessDialog());
        findViewById(R.id.access_status_action).setOnClickListener(v -> displayAccessDialog());
        findViewById(R.id.settings_access_card).setOnClickListener(v -> displayAccessDialog());
        findViewById(R.id.settings_access_action).setOnClickListener(v -> displayAccessDialog());
        updateAccessStatus();
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
        // Display warning if it's the first time
        displayWelcomeIfNeeded();
        // Refresh settings after 5 seconds
        refreshTimer = new Timer();
        refreshTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                runOnUiThread(() -> {
                    if (adapter != null) adapter.refresh();
                });
            }
        }, 5000);
    }

    private void setupTableTabs() {
        CharSequence[] tables = getResources().getTextArray(R.array.settings_table);
        for (int position = 0; position < tables.length; position++) {
            Chip chip = new Chip(this);
            chip.setId(1000 + position);
            chip.setText(tables[position]);
            chip.setCheckable(true);
            chip.setClickable(true);
            final int tablePosition = position;
            chip.setOnClickListener(v -> selectTable(tablePosition));
            tableTabs.addView(chip);
        }
        selectedTable = Math.max(0, Math.min(selectedTable, tables.length - 1));
        selectTable(selectedTable);
    }

    private void setupMainNavigation() {
        pageFlipper.setOnPageChangeListener(this::onMainPageChanged);
        bottomNavigation.setOnItemSelectedListener(item -> {
            int position;
            if (item.getItemId() == R.id.navigation_home) {
                position = 0;
            } else if (item.getItemId() == R.id.navigation_terminal) {
                position = 1;
            } else {
                position = 2;
            }
            showMainPage(position);
            return true;
        });
        showMainPage(selectedPage);
    }

    private void setupSettingsPage() {
        int mode = preferences.getInt("theme", AppCompatDelegate.getDefaultNightMode());
        int checkedId;
        if (mode == AppCompatDelegate.MODE_NIGHT_NO) {
            checkedId = R.id.theme_day;
        } else if (mode == AppCompatDelegate.MODE_NIGHT_YES) {
            checkedId = R.id.theme_night;
        } else if (mode == AppCompatDelegate.MODE_NIGHT_AUTO_BATTERY) {
            checkedId = R.id.theme_battery;
        } else {
            checkedId = R.id.theme_system;
        }
        themeOptions.check(checkedId);
        themeOptions.setOnCheckedChangeListener((group, checked) -> {
            int newMode;
            if (checked == R.id.theme_day) {
                newMode = AppCompatDelegate.MODE_NIGHT_NO;
            } else if (checked == R.id.theme_night) {
                newMode = AppCompatDelegate.MODE_NIGHT_YES;
            } else if (checked == R.id.theme_battery) {
                newMode = AppCompatDelegate.MODE_NIGHT_AUTO_BATTERY;
            } else {
                newMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            }
            preferences.edit().putInt("theme", newMode).apply();
            AppCompatDelegate.setDefaultNightMode(newMode);
        });
    }

    private void showMainPage(int position) {
        if (pageFlipper == null) return;
        position = Math.max(0, Math.min(position, pageFlipper.getChildCount() - 1));
        if (position != pageFlipper.getDisplayedChild()) {
            boolean forward = position > pageFlipper.getDisplayedChild();
            pageFlipper.setInAnimation(this,
                    forward ? android.R.anim.slide_in_right : android.R.anim.slide_in_left);
            pageFlipper.setOutAnimation(this,
                    forward ? android.R.anim.slide_out_left : android.R.anim.slide_out_right);
            pageFlipper.setDisplayedChild(position);
        }
        onMainPageChanged(position);
    }

    private void onMainPageChanged(int position) {
        if (position == 1 && !hasTerminalAccess()) {
            showMainPage(selectedPage == 0 ? 2 : 0);
            return;
        }
        selectedPage = position;
        if (bottomNavigation != null) {
            int navigationId = position == 0 ? R.id.navigation_home
                    : position == 1 ? R.id.navigation_terminal : R.id.navigation_settings;
            if (bottomNavigation.getSelectedItemId() != navigationId) {
                bottomNavigation.setSelectedItemId(navigationId);
            }
        }
        if (addNewItem != null) {
            if (position == 0 && adapter != null && adapter.canCreate()) addNewItem.show();
            else addNewItem.hide();
        }
        invalidateOptionsMenu();
    }

    private void runTerminalCommand() {
        if (!hasTerminalAccess()) {
            terminalResultStatus.setText(R.string.terminal_requires_privilege);
            return;
        }
        Editable editable = terminalCommand.getText();
        String command = editable == null ? "" : editable.toString().trim();
        if (command.isEmpty()) {
            terminalCommand.setError(getString(R.string.terminal_command_required));
            return;
        }
        terminalCommand.setError(null);
        terminalExecute.setEnabled(false);
        terminalResultStatus.setText(R.string.terminal_running);
        terminalOutput.setText("");
        terminalExecutor.execute(() -> {
            PrivilegeUtils.CommandResult result = PrivilegeUtils.executeTerminalCommand(this, command);
            runOnUiThread(() -> {
                terminalExecute.setEnabled(hasTerminalAccess());
                terminalResultStatus.setText(result.successful
                        ? R.string.terminal_succeeded : R.string.terminal_failed);
                StringBuilder display = new StringBuilder();
                if (!result.output.isEmpty()) display.append(result.output);
                if (!result.error.isEmpty()) {
                    if (display.length() > 0) display.append('\n');
                    display.append(result.error);
                }
                if (display.length() == 0) {
                    display.append(result.successful
                            ? getString(R.string.terminal_no_output)
                            : getString(R.string.terminal_requires_privilege));
                }
                terminalOutput.setText(display);
            });
        });
    }

    private void checkForUpdates(boolean userRequested) {
        long lastCheck = preferences.getLong("last_update_check", 0);
        if (updateCheckStarted) return;
        if (!userRequested && System.currentTimeMillis() - lastCheck < 24L * 60L * 60L * 1000L) return;
        updateCheckStarted = true;
        if (userRequested) updateStatus.setText(R.string.update_checking);
        checkUpdatesButton.setEnabled(false);
        updateExecutor.execute(() -> {
            try {
                UpdateChecker.Release release = UpdateChecker.checkForUpdate();
                preferences.edit().putLong("last_update_check", System.currentTimeMillis()).apply();
                runOnUiThread(() -> {
                    if (isFinishing() || isChangingConfigurations()) return;
                    updateCheckStarted = false;
                    checkUpdatesButton.setEnabled(true);
                    if (release == null) {
                        updateStatus.setText(R.string.no_newer_release);
                        return;
                    }
                    updateStatus.setText(getString(R.string.update_available_status, release.tag));
                    String lastPrompted = preferences.getString("last_prompted_update", "");
                    if (userRequested || !release.tag.equals(lastPrompted)) {
                        preferences.edit().putString("last_prompted_update", release.tag).apply();
                        showUpdateDialog(release);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
                preferences.edit().putLong("last_update_check", System.currentTimeMillis()).apply();
                runOnUiThread(() -> {
                    if (isFinishing() || isChangingConfigurations()) return;
                    updateCheckStarted = false;
                    checkUpdatesButton.setEnabled(true);
                    updateStatus.setText(R.string.update_check_failed);
                });
            }
        });
    }

    private void showUpdateDialog(@NonNull UpdateChecker.Release release) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_available_title)
                .setMessage(getString(R.string.update_available_message, release.tag, BuildConfig.VERSION_NAME))
                .setPositiveButton(R.string.view_update, (dialog, which) -> openExternalLink(release.url))
                .setNegativeButton(R.string.update_later, null)
                .show();
    }

    private void openExternalLink(@NonNull String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.no_browser_available, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.activity_editor_actions, menu);
        // Search view
        searchView = (SearchView) menu.findItem(R.id.action_search).getActionView();
        // Set query listener
        searchView.setOnQueryTextListener(this);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        boolean onHome = selectedPage == 0;
        MenuItem search = menu.findItem(R.id.action_search);
        MenuItem export = menu.findItem(R.id.action_export);
        if (search != null) search.setVisible(onHome);
        if (export != null) export.setVisible(onHome);
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_export) {
            post21SaveLauncher.launch(getFileName());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateAccessStatus();
        updateEmptyState();
        if (adbSetupPending && hasSecureSettingsPermission()) {
            adbSetupPending = false;
            completeAccessSetup(PrivilegeUtils.ACCESS_MODE_ADB, true);
            if (adbDialog != null) {
                adbDialog.dismiss();
                adbDialog = null;
            }
        }
        if (preferences.getBoolean("onboarding_completed", false)
                && getPreferences(MODE_PRIVATE).getBoolean("has_warned", false)) {
            checkForUpdates(false);
        }
    }

    @Override
    protected void onDestroy() {
        if (refreshTimer != null) {
            refreshTimer.cancel();
            refreshTimer = null;
        }
        terminalExecutor.shutdownNow();
        updateExecutor.shutdownNow();
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (selectedPage != 0) {
            showMainPage(0);
            return;
        }
        super.onBackPressed();
    }

    private void updateAccessStatus() {
        if (accessStatusDetail == null) return;
        int status;
        String accessMode = preferences.getString(PrivilegeUtils.PREF_ACCESS_MODE, null);
        if (PrivilegeUtils.ACCESS_MODE_ROOT.equals(accessMode) && PrivilegeUtils.hasRoot()) {
            status = R.string.access_root_ready;
        } else if (PrivilegeUtils.ACCESS_MODE_SHIZUKU.equals(accessMode)
                && PrivilegeUtils.hasShizukuPermission()) {
            status = R.string.access_shizuku_ready;
        } else if (PrivilegeUtils.ACCESS_MODE_SHIZUKU.equals(accessMode) && PrivilegeUtils.hasShizuku()) {
            status = R.string.access_shizuku_available;
        } else if (PrivilegeUtils.ACCESS_MODE_ADB.equals(accessMode) && hasSecureSettingsPermission()) {
            status = R.string.access_adb_ready;
        } else {
            status = R.string.access_required;
        }
        accessStatusDetail.setText(status);
        if (settingsAccessDetail != null) settingsAccessDetail.setText(status);
        boolean terminalAvailable = hasTerminalAccess();
        if (terminalExecute != null) {
            terminalExecute.setEnabled(terminalAvailable);
        }
        if (terminalResultStatus != null) {
            terminalResultStatus.setText(terminalAvailable
                    ? R.string.terminal_ready : R.string.terminal_requires_privilege);
        }
        if (bottomNavigation != null) {
            MenuItem terminalItem = bottomNavigation.getMenu().findItem(R.id.navigation_terminal);
            if (terminalItem != null) terminalItem.setEnabled(terminalAvailable);
            if (!terminalAvailable && selectedPage == 1) showMainPage(0);
        }
    }

    private boolean hasTerminalAccess() {
        String accessMode = preferences.getString(PrivilegeUtils.PREF_ACCESS_MODE, null);
        if (PrivilegeUtils.ACCESS_MODE_ROOT.equals(accessMode)) {
            return PrivilegeUtils.hasRoot();
        }
        return PrivilegeUtils.ACCESS_MODE_SHIZUKU.equals(accessMode)
                && PrivilegeUtils.hasShizukuPermission();
    }

    private boolean hasSecureSettingsPermission() {
        return androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.WRITE_SECURE_SETTINGS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void updateEmptyState() {
        if (emptyState == null || adapter == null) return;
        boolean isEmpty = adapter.getItemCount() == 0;
        emptyState.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        if (!isEmpty) return;
        if (currentQuery.isEmpty()) {
            emptyStateTitle.setText(R.string.empty_state_title);
            emptyStateMessage.setText(R.string.empty_state_message);
        } else {
            emptyStateTitle.setText(R.string.empty_search_title);
            emptyStateMessage.setText(getString(R.string.empty_search_message, currentQuery));
        }
    }

    private void displayAccessDialog() {
        showPermissionModeDialog(false);
    }

    private void showPermissionModeDialog(boolean onboarding) {
        if (!onboarding) onboardingInProgress = false;
        boolean rootAvailable = PrivilegeUtils.hasRoot();
        boolean shizukuAvailable = PrivilegeUtils.hasShizuku();
        boolean shizukuGranted = PrivilegeUtils.hasShizukuPermission();
        boolean adbGranted = hasSecureSettingsPermission();
        CharSequence[] items = {
                getString(R.string.access_option, getString(R.string.access_root),
                        getString(rootAvailable ? R.string.access_mode_ready : R.string.access_mode_request)),
                getString(R.string.access_option, getString(R.string.access_shizuku),
                        getString(shizukuGranted ? R.string.access_mode_ready
                                : shizukuAvailable ? R.string.access_mode_request : R.string.access_mode_unavailable)),
                getString(R.string.access_option, getString(R.string.access_adb),
                        getString(adbGranted ? R.string.access_mode_ready : R.string.access_mode_request))
        };

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.access_title)
                .setMessage(onboarding ? R.string.permission_method_prompt : R.string.access_description)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        activateRoot(onboarding);
                    } else if (which == 1) {
                        if (!shizukuAvailable) {
                            Toast.makeText(this, R.string.shizuku_unavailable, Toast.LENGTH_LONG).show();
                        } else if (!shizukuGranted) {
                            onboardingInProgress = onboarding;
                            PrivilegeUtils.requestShizukuPermission();
                            Toast.makeText(this, R.string.access_permission_requested, Toast.LENGTH_SHORT).show();
                        } else {
                            activateShizuku(onboarding);
                        }
                    } else {
                        showAdbCommandDialog(onboarding);
                    }
                })
                .setNegativeButton(onboarding ? R.string.set_up_later : R.string.close,
                        (dialog, which) -> {
                            if (onboarding) postStartupWarning();
                        })
                .show();
    }

    private void activateRoot(boolean onboarding) {
        com.topjohnwu.superuser.Shell.getShell();
        if (PrivilegeUtils.grantSecureSettingsWithRoot(this)) {
            completeAccessSetup(PrivilegeUtils.ACCESS_MODE_ROOT, onboarding);
        } else {
            onboardingInProgress = false;
            Toast.makeText(this, R.string.root_setup_failed, Toast.LENGTH_LONG).show();
            updateAccessStatus();
        }
    }

    private void activateShizuku(boolean onboarding) {
        boolean granted = PrivilegeUtils.grantSecureSettingsWithShizuku(this);
        if (granted) {
            completeAccessSetup(PrivilegeUtils.ACCESS_MODE_SHIZUKU, onboarding);
        } else {
            onboardingInProgress = false;
            Toast.makeText(this, R.string.access_shizuku_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void showAdbCommandDialog(boolean onboarding) {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_adb_command, null);
        String command = getString(R.string.access_adb_command, getPackageName());
        ((TextView) dialogView.findViewById(R.id.adb_command)).setText(command);
        adbSetupPending = onboarding;
        adbDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.adb_setup_title)
                .setView(dialogView)
                .setPositiveButton(R.string.copy_command, null)
                .setNegativeButton(R.string.i_ran_command, null)
                .setNeutralButton(R.string.close, (dialog, which) -> {
                    adbSetupPending = false;
                    adbDialog = null;
                    if (onboarding) postStartupWarning();
                })
                .create();
        adbDialog.setOnCancelListener(dialogInterface -> {
            adbSetupPending = false;
            adbDialog = null;
            if (onboarding) postStartupWarning();
        });
        adbDialog.setOnShowListener(dialogInterface -> {
            adbDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    ClipboardManager clipboard =
                            (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(
                                android.content.ClipData.newPlainText("ADB command", command));
                    }
                    Toast.makeText(this, R.string.adb_command_copied, Toast.LENGTH_LONG).show();
                });
            adbDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
                if (hasSecureSettingsPermission()) {
                    adbDialog.dismiss();
                    completeAccessSetup(PrivilegeUtils.ACCESS_MODE_ADB, onboarding);
                    adbDialog = null;
                } else {
                    Toast.makeText(this, R.string.adb_permission_not_detected, Toast.LENGTH_LONG).show();
                }
            });
        });
        adbDialog.show();
    }

    private void completeAccessSetup(@NonNull String mode, boolean onboarding) {
        adbSetupPending = false;
        SharedPreferences.Editor editor = preferences.edit()
                .putString(PrivilegeUtils.PREF_ACCESS_MODE, mode);
        if (onboarding) {
            editor.putBoolean("onboarding_completed", true);
            onboardingInProgress = false;
        }
        editor.apply();
        Toast.makeText(this, onboarding ? R.string.onboarding_complete : R.string.access_ready,
                Toast.LENGTH_SHORT).show();
        updateAccessStatus();
        if (onboarding) postStartupWarning();
    }

    private void selectTable(int position) {
        if (position == selectedTable && adapter != null) return;
        selectedTable = position;
        preferences.edit().putInt(SELECTED_TABLE, position).apply();
        if (tableTabs != null && position < tableTabs.getChildCount()) {
            Chip selectedChip = (Chip) tableTabs.getChildAt(position);
            tableTabs.check(selectedChip.getId());
        }
        currentQuery = "";
        listView.setAdapter(adapter = adapterProvider.getRecyclerAdapter(position));
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                updateEmptyState();
            }

            @Override
            public void onItemRangeChanged(int positionStart, int itemCount) {
                updateEmptyState();
            }

            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                updateEmptyState();
            }

            @Override
            public void onItemRangeRemoved(int positionStart, int itemCount) {
                updateEmptyState();
            }
        });
        updateEmptyState();
        if (addNewItem != null && selectedPage == 0 && adapter.canCreate()) {
            addNewItem.show();
        } else if (addNewItem != null) addNewItem.hide();
        if (searchView != null) {
            searchView.setQuery(null, false);
            searchView.clearFocus();
            searchView.setIconified(true);
        }
    }

    @Override
    public void onRestoreInstanceState(@NonNull Bundle bundle) {
        selectTable(bundle.getInt(SELECTED_TABLE, TableTypeInt.TABLE_SYSTEM));
        showMainPage(bundle.getInt(SELECTED_PAGE, 0));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle bundle) {
        super.onSaveInstanceState(bundle);
        bundle.putInt(SELECTED_TABLE, selectedTable);
        bundle.putInt(SELECTED_PAGE, selectedPage);
    }

    @Override
    public boolean onQueryTextSubmit(String query) {
        return false;
    }

    @Override
    public boolean onQueryTextChange(String newText) {
        currentQuery = newText == null ? "" : newText.trim();
        if (adapter != null) {
            adapter.filter(currentQuery.toLowerCase(Locale.ROOT));
        }
        updateEmptyState();
        return false;
    }

    private String getFileName() {
        return "SetEdit-" + System.currentTimeMillis() + ".json";
    }

    private void saveAsJson(OutputStream os) throws JSONException, IOException {
        String jsonString = EditorUtils.getJson(adapter.getAllItems(), adapter instanceof SettingsRecyclerAdapter ?
                ((SettingsRecyclerAdapter) adapter).getSettingsType() : null);
        os.write(jsonString.getBytes());
    }
}
