// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.construct;

import com.jfoenix.validation.base.ValidatorBase;
import javafx.beans.NamedArg;
import javafx.scene.control.TextInputControl;

import static org.jackhuang.hmcl.setting.Accounts.USERNAME_CHECKER_PATTERN;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

public class UserNameValidator extends ValidatorBase {

    public UserNameValidator() {
        this(i18n("account.invailed_name"));
    }

    public UserNameValidator(@NamedArg("message") String message) {
        super(message);
    }

    @Override
    protected void eval() {
        if (srcControl.get() instanceof TextInputControl textField) {
            evalTextInputField(textField);
        }
    }

    private void evalTextInputField(TextInputControl textField) {
        String username = textField.getText();
        hasErrors.set(username == null || username.length() < 3 || username.length() > 16
                || !USERNAME_CHECKER_PATTERN.matcher(username).matches());
    }
}
