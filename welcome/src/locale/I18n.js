import en from "./en";
import nl from "./nl";

import {I18n as I18nRemote} from "i18n-js";
import {enOverride, nlOverride} from "../appCustomizations";

import {getParameterByName} from "../utils/QueryParameters";
import {isEmpty} from "../utils/Utils";
import Cookies from "js-cookie";
import {reportError} from "../api";
import {useAppStore} from "../stores/AppStore";

const I18n = new I18nRemote({
    en: en,
    nl: nl,
});

// Per-key overrides; i18n-js store() deep-merges, so only differing keys are needed
[["en", enOverride], ["nl", nlOverride]].forEach(([locale, override]) => override && I18n.store({[locale]: override}));

// DetermineLanguage based on parameter, cookie and finally navigator
let parameterByName = getParameterByName("lang", window.location.search);

if (isEmpty(parameterByName)) {
    parameterByName = Cookies.get("lang");
}

if (isEmpty(parameterByName)) {
    parameterByName = navigator.language.toLowerCase().substring(0, 2);
}
if (["nl", "en"].indexOf(parameterByName) === -1) {
    parameterByName = "en";
}
I18n.locale = parameterByName;

I18n.missingTranslation.register("report-error", (i18n, scope) => {
    const user = useAppStore.getState().user;
    if (user && user.id) {
        reportError({"Missing translation": scope});
    }
    return `[missing "${scope}" translation]`;
});
I18n.missingBehavior = "report-error";

export default I18n;
