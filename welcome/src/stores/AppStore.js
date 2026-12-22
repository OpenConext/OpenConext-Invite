import { create } from 'zustand'

const DARK_KEY = "darkMode";

// Guarded, because the store is also imported in tests that run without a DOM
const hasDom = typeof window !== "undefined" && typeof document !== "undefined";
const darkQuery = hasDom ? window.matchMedia?.("(prefers-color-scheme: dark)") : null;

const storedDark = () => {
    try {
        return hasDom ? localStorage.getItem(DARK_KEY) : null;
    } catch {
        return null;
    }
};

// An explicit choice wins, otherwise follow the OS setting
const readDark = () => {
    const stored = storedDark();
    return stored === null ? Boolean(darkQuery?.matches) : stored === "true";
};

export const useAppStore = create(set => ({
    dark: readDark(),
    toggleDark: () => set(state => {
        const dark = !state.dark;
        try {
            localStorage.setItem(DARK_KEY, String(dark));
        } catch {
            // storage unavailable, the preference just isn't remembered
        }
        return {dark};
    }),
    csrfToken: null,
    config: {},
    user: {},
    invitation: {},
    authenticated: false,
    objectRole: "",
    flash: {msg: "", className: "hide", type: "info"},
    setFlash: (message, type) => {
        set({flash: {msg: message, type: type || "info"}});
        if (!type || type === "info") {
            setTimeout(() => set({flash: {}}), 5000);
        }
    },
    clearFlash: () => set({flash: {}}),
    //[{path: "/roles/4", value: role.name}]
    breadcrumbPath: []
}));

// The store is the single source of truth, the class on <html> just mirrors it
const applyDark = ({dark}) => document.documentElement.classList.toggle("dark", dark);
if (hasDom) {
    applyDark(useAppStore.getState());
    useAppStore.subscribe(applyDark);
}

// Follow live OS changes until the user has made an explicit choice
darkQuery?.addEventListener("change", e => {
    if (storedDark() === null) {
        useAppStore.setState({dark: e.matches});
    }
});
