// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.construct;

import com.jfoenix.validation.base.ValidatorBase;
import javafx.beans.NamedArg;
import javafx.scene.control.TextInputControl;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static org.jackhuang.hmcl.setting.Accounts.USERNAME_CHECKER_PATTERN;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Validates Minecraft usernames in text input controls.
@NotNullByDefault
public class UserNameValidator extends ValidatorBase {

    /// Creates a validator with the default localized message.
    public UserNameValidator() {
        this(i18n("account.invailed_name"));
    }

    /// Creates a validator with the given message.
    public UserNameValidator(@NamedArg("message") String message) {
        super(message);
    }

    /// Validates the source when it is a text input control.
    @Override
    protected void eval() {
        if (srcControl.get() instanceof TextInputControl textField) {
            evalTextInputField(textField);
        }
    }

    /// Marks the field invalid when its value violates the username rules.
    private void evalTextInputField(TextInputControl textField) {
        @Nullable String username = textField.getText();
        hasErrors.set(username == null || username.length() < 3 || username.length() > 16
                || !USERNAME_CHECKER_PATTERN.matcher(username).matches());
    }
}
