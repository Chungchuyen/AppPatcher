package com.ez.zalopatch;

import com.apppatcher.module.R;

import android.app.Activity;
import android.content.Context;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Filter;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.AppCompatAutoCompleteTextView;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.core.content.ContextCompat;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;

public final class TranslationApiDialog {
    public static final int PROMPT_MAX_CHARS = 1000;
    /** Order matches {@code zp_translate_api_providers}; the last entry is Custom. */
    static final String[] PROVIDER_ENDPOINTS = {
            TranslationApiConfig.DEFAULT_ENDPOINT,
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            "https://openrouter.ai/api/v1/chat/completions",
            "https://api.deepseek.com/chat/completions",
            "https://api.groq.com/openai/v1/chat/completions",
            "http://localhost:11434/v1/chat/completions"};
    static final int PROVIDER_CUSTOM = PROVIDER_ENDPOINTS.length;
    private static final Map<String, Integer> ENDPOINT_ERRORS = Map.of(
            "empty", R.string.zp_translate_api_endpoint_empty,
            "has_query_or_fragment", R.string.zp_translate_api_endpoint_query_fragment,
            "has_credentials", R.string.zp_translate_api_endpoint_credentials,
            "insecure", R.string.zp_translate_api_endpoint_insecure);
    private static final Map<TranslationEngine.FailureKind, Integer> FAILURE_LABELS = Map.of(
            TranslationEngine.FailureKind.NOT_CONFIGURED, R.string.zp_tr_err_setup,
            TranslationEngine.FailureKind.AUTH, R.string.zp_tr_err_auth,
            TranslationEngine.FailureKind.RATE_LIMITED, R.string.zp_tr_err_rate,
            TranslationEngine.FailureKind.QUOTA, R.string.zp_tr_err_quota,
            TranslationEngine.FailureKind.MODEL_UNAVAILABLE, R.string.zp_tr_err_model,
            TranslationEngine.FailureKind.TIMEOUT, R.string.zp_tr_err_timeout,
            TranslationEngine.FailureKind.NETWORK, R.string.zp_tr_err_network,
            TranslationEngine.FailureKind.SERVER, R.string.zp_tr_err_server);

    private TranslationApiDialog() {}

    static int endpointErrorRes(String problem) {
        return ENDPOINT_ERRORS.getOrDefault(problem, R.string.zp_translate_api_endpoint_malformed);
    }

    /** Short localized label for a translation failure, shared by the chat bar, compose strip, and this dialog. */
    public static int failureLabel(TranslationEngine.FailureKind kind) {
        return FAILURE_LABELS.getOrDefault(kind, R.string.zp_tr_err_failed);
    }

    /** Provider index for an endpoint's host, or {@link #PROVIDER_CUSTOM}. */
    static int inferProvider(String endpoint) {
        String host = hostOf(endpoint);
        return IntStream.range(0, PROVIDER_ENDPOINTS.length).filter(i -> !host.isEmpty() && host.equals(hostOf(PROVIDER_ENDPOINTS[i])))
                .findFirst().orElse(PROVIDER_CUSTOM);
    }

    private static String hostOf(String endpoint) {
        try { return Objects.requireNonNullElse(new URI(endpoint.trim()).getHost(), "").toLowerCase(Locale.ROOT); }
        catch (Exception malformed) { return ""; }
    }

    public static String summary(Context storageContext, Context uiContext) {
        TranslationApiConfig cfg = TranslationApiStore.load(storageContext);
        return cfg.isConfigured() ? cfg.model
                : uiContext.getString(R.string.zp_translate_api_not_configured);
    }

    public static void show(Activity activity, Context storageContext, Context c, Runnable onSaved) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        TranslationApiConfig current = TranslationApiStore.load(storageContext);
        String[] providers = c.getResources().getStringArray(R.array.zp_translate_api_providers);
        FieldBox providerBox = new FieldBox(c, new AppCompatAutoCompleteTextView(c));
        AppCompatAutoCompleteTextView provider = (AppCompatAutoCompleteTextView) providerBox.getEditText();
        provider.setInputType(InputType.TYPE_NULL);
        providerBox.setHint(R.string.zp_translate_api_provider);
        provider.setAdapter(new NoFilterArrayAdapter<>(c, android.R.layout.simple_dropdown_item_1line, providers));
        provider.setText(providers[inferProvider(current.endpoint)], false);
        provider.setOnClickListener(v -> provider.showDropDown());
        provider.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) provider.showDropDown(); });
        FieldBox endpointBox = box(c, R.string.zp_translate_api_endpoint_hint, current.endpoint, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        FieldBox keyBox = box(c, R.string.zp_translate_api_key_hint, "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        FieldBox modelBox = box(c, R.string.zp_translate_api_model_hint, current.model, InputType.TYPE_CLASS_TEXT);
        FieldBox promptBox = box(c, R.string.zp_translate_api_prompt_hint, current.customPrompt, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        promptBox.setHelperText(c.getString(R.string.zp_translate_api_prompt_helper));
        promptBox.setCounterEnabled(true); promptBox.setCounterMaxLength(PROMPT_MAX_CHARS);
        promptBox.getEditText().setFilters(new InputFilter[]{new InputFilter.LengthFilter(PROMPT_MAX_CHARS)}); promptBox.getEditText().setMaxLines(4);
        boolean[] clearKey = {false};
        if (!current.apiKey.isEmpty()) {
            keyBox.setHint(c.getString(R.string.zp_translate_api_key_saved_hint, current.maskedApiKey()));
            keyBox.setClearAction(R.string.zp_clear, android.R.drawable.ic_menu_close_clear_cancel,
                    v -> { clearKey[0] = true; keyBox.setHint(R.string.zp_translate_api_key_hint); keyBox.setClearActionVisible(false); });
        }
        AppCompatButton modelsBtn = new AppCompatButton(c, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        modelsBtn.setText(R.string.zp_translate_api_models);
        LinearLayout modelRow = new LinearLayout(c), statusRow = new LinearLayout(c);
        modelRow.setGravity(Gravity.CENTER_VERTICAL); statusRow.setGravity(Gravity.CENTER_VERTICAL); statusRow.setVisibility(View.GONE);
        modelRow.addView(modelBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); modelRow.addView(modelsBtn);
        TextView status = new TextView(c);
        status.setTextIsSelectable(true); status.setPadding(dp(c, 8), 0, 0, 0);
        statusRow.addView(new ProgressBar(c, null, android.R.attr.progressBarStyleSmall), new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16))); statusRow.addView(status);
        LinearLayout form = new LinearLayout(c);
        form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        for (View v : new View[]{providerBox, endpointBox, keyBox, modelRow, promptBox, statusRow}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(c, 8); form.addView(v, lp);
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(c).setTitle(R.string.zp_translate_api_title).setView(scroll)
                .setPositiveButton(R.string.zp_save, null).setNeutralButton(R.string.zp_translate_api_test, null).setNegativeButton(R.string.zp_cancel, null).create();
        // Test and Models results stay visible until any field changes.
        for (FieldBox b : new FieldBox[]{endpointBox, keyBox, modelBox, promptBox}) {
            b.getEditText().addTextChangedListener(afterChange(() -> { statusRow.setVisibility(View.GONE); endpointBox.setError(null); }));
        }
        provider.setOnItemClickListener((parent, view, which, id) -> {
            // `which` is the position in the dropdown as shown, so resolve the
            // provider by the clicked item itself, never by position: if the
            // shown list were ever a filtered subset, `which` would point at
            // the wrong entry in PROVIDER_ENDPOINTS (position 0 = OpenAI).
            int providerIndex = Arrays.asList(providers).indexOf(String.valueOf(parent.getItemAtPosition(which)));
            if (providerIndex < 0) return;
            if (providerIndex < PROVIDER_ENDPOINTS.length) endpointBox.getEditText().setText(PROVIDER_ENDPOINTS[providerIndex]);
            if (providerIndex == 0) modelBox.getEditText().setText(TranslationApiConfig.DEFAULT_MODEL);
        });
        Supplier<TranslationApiConfig> read = () -> current.withEdited(text(endpointBox), text(keyBox), text(modelBox), text(promptBox), clearKey[0] && text(keyBox).isBlank());
        BooleanSupplier endpointOk = () -> {
            String raw = text(endpointBox).trim(), problem = raw.isEmpty() ? "" : TranslationApiConfig.validateEndpoint(raw);
            endpointBox.setError(problem.isEmpty() ? null : c.getString(R.string.zp_translate_api_invalid_endpoint, c.getString(endpointErrorRes(problem))));
            return problem.isEmpty();
        };
        BiConsumer<View, Function<TranslationApiConfig, TranslationEngine.Outcome>> run = (button, call) -> {
            if (!endpointOk.getAsBoolean()) return;
            TranslationApiConfig candidate = read.get();
            button.setEnabled(false); showStatus(statusRow, null);
            new Thread(() -> {
                TranslationEngine.Outcome out = call.apply(candidate);
                activity.runOnUiThread(() -> { if (dialog.isShowing()) { button.setEnabled(true); showStatus(statusRow, out); } });
            }, "zp-api-check").start();
        };
        modelsBtn.setOnClickListener(v -> run.accept(v, cfg -> {
            TranslationEngine.ModelListOutcome res = TranslationEngine.listModels(cfg);
            CharSequence[] items = res.models.toArray(new CharSequence[0]);
            activity.runOnUiThread(() -> Optional.of(items).filter(i -> res.ok() && dialog.isShowing()).ifPresent(i -> new AlertDialog.Builder(c)
                    .setTitle(R.string.zp_translate_api_model_hint).setItems(i, (d2, which) -> modelBox.getEditText().setText(i[which])).show()));
            return new TranslationEngine.Outcome("", "", TranslationEngine.Route.AI, res.error, res.failureKind, 0L, TranslationEngine.FailureKind.NONE, "");
        }));
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!endpointOk.getAsBoolean()) return;
                if (!TranslationApiStore.save(storageContext, read.get())) { Toast.makeText(c, R.string.zp_settings_save_failed, Toast.LENGTH_SHORT).show(); return; }
                onSaved.run(); dialog.dismiss();
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> run.accept(v, TranslationEngine::testCustomApi));
        });
        dialog.show();
    }

    /** Null outcome shows the spinner; a model-list success arrives with an empty error and hides the row. */
    private static void showStatus(LinearLayout row, TranslationEngine.Outcome out) {
        Context c = row.getContext();
        TextView text = (TextView) row.getChildAt(1);
        boolean busy = out == null, ok = !busy && out.ok(), listed = !busy && !ok && out.failureKind == TranslationEngine.FailureKind.NONE;
        row.setVisibility(listed ? View.GONE : View.VISIBLE); row.getChildAt(0).setVisibility(busy ? View.VISIBLE : View.GONE);
        text.setTextColor(ContextCompat.getColor(c, busy || ok ? R.color.zp_on_surface : R.color.zp_status_error));
        text.setText(busy ? c.getString(R.string.zp_translate_api_testing) : ok ? c.getString(R.string.zp_translate_api_test_ok, out.translatedText)
                : c.getString(failureLabel(out.failureKind)) + (out.error.isEmpty() ? "" : "\n" + out.error));
    }

    private static String text(FieldBox box) { return String.valueOf(box.getEditText().getText()); }

    private static FieldBox box(Context c, int hintRes, String value, int inputType) {
        AppCompatEditText edit = new AppCompatEditText(c);
        edit.setInputType(inputType);
        edit.setText(value);
        FieldBox box = new FieldBox(c, edit);
        box.setHint(hintRes);
        return box;
    }

    /**
     * ArrayAdapter whose filter never narrows the list: the provider dropdown
     * must always show all providers, whatever text the field currently holds.
     * The default ArrayAdapter filter matches the current text, so opening the
     * dropdown while e.g. "Gemini" is shown would leave only that one row.
     */
    private static final class NoFilterArrayAdapter<T> extends ArrayAdapter<T> {
        private final T[] items;

        NoFilterArrayAdapter(Context context, int resource, T[] objects) {
            super(context, resource, objects);
            items = objects;
        }

        @Override
        public Filter getFilter() {
            return new Filter() {
                @Override
                protected FilterResults performFiltering(CharSequence constraint) {
                    FilterResults results = new FilterResults();
                    results.values = items;
                    results.count = items.length;
                    return results;
                }

                @Override
                protected void publishResults(CharSequence constraint, FilterResults results) {
                    // The backing data is never narrowed, so just refresh the dropdown.
                    notifyDataSetChanged();
                }
            };
        }
    }

    /**
     * AppCompat replacement for the Material text field: a small label above the
     * edit text, an error line under it, and an optional helper/counter row plus
     * a clear action at the end of the field. Only the surface this dialog uses
     * is implemented; validation, save and test logic are untouched.
     */
    private static final class FieldBox extends LinearLayout {
        private final EditText edit;
        private final TextView label;
        private final TextView error;
        private final TextView helper;
        private final TextView counter;
        private final ImageButton clearAction;
        private int counterMaxLength;
        private boolean counterEnabled;

        FieldBox(Context context, EditText edit) {
            super(context);
            setOrientation(VERTICAL);
            this.edit = edit;
            label = new TextView(context);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTextColor(ContextCompat.getColor(context, R.color.zp_text_secondary));
            addView(label, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(edit, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            clearAction = new ImageButton(context);
            clearAction.setVisibility(GONE);
            clearAction.setBackground(null);
            row.addView(clearAction, new LinearLayout.LayoutParams(dp(context, 32), dp(context, 32)));
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            error = new TextView(context);
            error.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            error.setTextColor(ContextCompat.getColor(context, R.color.zp_status_error));
            error.setVisibility(GONE);
            addView(error, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            LinearLayout bottom = new LinearLayout(context);
            bottom.setOrientation(HORIZONTAL);
            helper = new TextView(context);
            helper.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            helper.setTextColor(ContextCompat.getColor(context, R.color.zp_text_secondary));
            helper.setVisibility(GONE);
            bottom.addView(helper, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            counter = new TextView(context);
            counter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            counter.setTextColor(ContextCompat.getColor(context, R.color.zp_text_secondary));
            counter.setVisibility(GONE);
            bottom.addView(counter);
            addView(bottom, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            edit.addTextChangedListener(afterChange(this::updateCounter));
        }

        EditText getEditText() {
            return edit;
        }

        void setHint(CharSequence hint) {
            label.setText(hint);
        }

        void setHint(int hintRes) {
            label.setText(hintRes);
        }

        void setError(CharSequence message) {
            error.setText(message == null ? "" : message);
            error.setVisibility(message == null || message.length() == 0 ? GONE : VISIBLE);
        }

        void setHelperText(CharSequence message) {
            helper.setText(message == null ? "" : message);
            helper.setVisibility(message == null || message.length() == 0 ? GONE : VISIBLE);
        }

        void setCounterEnabled(boolean enabled) {
            counterEnabled = enabled;
            updateCounter();
        }

        void setCounterMaxLength(int maxLength) {
            counterMaxLength = maxLength;
            updateCounter();
        }

        void setClearAction(int contentDescriptionRes, int iconRes, OnClickListener listener) {
            clearAction.setImageResource(iconRes);
            clearAction.setContentDescription(getContext().getString(contentDescriptionRes));
            clearAction.setOnClickListener(listener);
            clearAction.setVisibility(VISIBLE);
        }

        void setClearActionVisible(boolean visible) {
            clearAction.setVisibility(visible ? VISIBLE : GONE);
        }

        private void updateCounter() {
            if (!counterEnabled || counterMaxLength <= 0) {
                counter.setVisibility(GONE);
                return;
            }
            counter.setVisibility(VISIBLE);
            counter.setText(edit.getText() == null ? "0/" + counterMaxLength
                    : edit.getText().length() + "/" + counterMaxLength);
        }
    }

    public static TextWatcher afterChange(Runnable action) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) {}
            @Override public void afterTextChanged(Editable s) { action.run(); }
        };
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }
}
