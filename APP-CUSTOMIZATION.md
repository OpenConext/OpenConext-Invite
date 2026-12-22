# App Customization

Besides the usual configuration, the app can be customized by cloning a customization repository into
`app-customizations` (git ignored).
The SURF version is used as example, replace it with your own repository to apply your own customizations.

```shell
git clone git@github.com:OpenConext/OpenConext-invite-custom-surf.git app-customizations
```

The `app-customizations` folder contains the `client`, `welcome` and `server` overrides. To apply them, run [
`link-customizations.sh`](link-customizations.sh) from the repository root:

```shell
./link-customizations.sh
```

To remove them, run [`unlink-customizations.sh`](unlink-customizations.sh):

```shell
./unlink-customizations.sh
```

Restart the dev server / application after linking or unlinking.

# Current customizations

## Client GUI

Entry point: [
`client/src/appCustomizations/myCustomizations/index.js`](client/src/appCustomizations/myCustomizations/index.js)
(symlink to: [`app-customizations/client/index.js`](app-customizations/client/index.js))

- `appCustomization` slots: `appLogo` (sidebar brand logo) and `footerLogo`, as React nodes (e.g. an SVG used as
  `<Logo />`). Omitted slots (`undefined`) keep the default, `null` removes the slot.
- Translation overrides: `enOverride`, `nlOverride`, `ptOverride`. Only keys that differ from the defaults in [
  `en.js`](client/src/locale/en.js), [`nl.js`](client/src/locale/nl.js) and [`pt.js`](client/src/locale/pt.js) are
  needed.

## Welcome GUI

Entry point: [
`welcome/src/appCustomizations/myCustomizations/index.js`](welcome/src/appCustomizations/myCustomizations/index.js)
(symlink to: [`app-customizations/welcome/index.js`](app-customizations/welcome/index.js))

- `appCustomization` slot: `footerLogo`, same semantics as in the client.
- Translation overrides: `enOverride`, `nlOverride`. Only keys that differ from the defaults in [
  `en.js`](welcome/src/locale/en.js) and [`nl.js`](welcome/src/locale/nl.js) are needed.

## Server

- Email templates: files in [
  `server/src/main/resources/myCustomizations/templates`](server/src/main/resources/myCustomizations/templates/README.md)
  (symlink to [`app-customizations/server/templates`](app-customizations/server/templates/README.md)) take precedence
  over `server/src/main/resources/templates`. Missing files fall back to the default.
- [`subjects.json`](server/src/main/resources/templates/subjects.json) is the exception: it is replaced as a whole.
