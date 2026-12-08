// Optional overlay: symlink app-customizations/<module> to ./myCustomizations (see APP-CUSTOMIZATION.md).
// A missing symlink results in an empty glob, hence no overrides.
const overrides = import.meta.glob("./myCustomizations/index.js", {eager: true});
const mod = overrides["./myCustomizations/index.js"] ?? {};

export const enOverride = mod.enOverride;
export const nlOverride = mod.nlOverride;
export const ptOverride = mod.ptOverride;
