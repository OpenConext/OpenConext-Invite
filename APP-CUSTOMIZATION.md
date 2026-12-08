# App Customization

Besides the usual configuration, the app can be customized by cloning a customization repository into `app-customizations` (git ignored).
The SURF version is used as example, replace it with your own repository to apply your own customizations.

```shell
git clone git@github.com:OpenConext/OpenConext-invite-custom-surf.git app-customizations
```

The `app-customizations` folder contains the `client`, `welcome` and `server` overrides. To apply them, symlink the folders as described below.
Run the commands from the repository root. The symlink targets are relative to the location of the link itself (not the current directory), hence the `../` segments.
Restart the dev server / application after creating or removing a symlink.

## client

Expects `app-customizations/client/index.js` exporting `appCustomization` and / or `enOverride`, `nlOverride`, `ptOverride`.
`appCustomization` slots (React nodes, e.g. an SVG import used as `<Logo />`): `appLogo` (sidebar brand logo) and `footerLogo`. Omitted slots keep the default, `null` removes the slot. Only the keys that differ from the defaults in `client/src/locale` are needed.

```shell
ln -sfn ../../../app-customizations/client client/src/appCustomizations/myCustomizations
```

Removing symlink

```shell
unlink client/src/appCustomizations/myCustomizations
```

## welcome

Expects `app-customizations/welcome/index.js` exporting `appCustomization` and / or `enOverride`, `nlOverride`. `appCustomization` slot: `footerLogo`, same semantics as in `client`. Only the keys that differ from the defaults in `welcome/src/locale` are needed.

```shell
ln -sfn ../../../app-customizations/welcome welcome/src/appCustomizations/myCustomizations
```

Removing symlink

```shell
unlink welcome/src/appCustomizations/myCustomizations
```

## server

Email templates: any file in `app-customizations/server/templates` takes precedence over the default in `server/src/main/resources/templates`.
Files that are not present fall back to the default, except `subjects.json` which is replaced as a whole.

```shell
ln -sfn ../../../../app-customizations/server server/src/main/resources/myCustomizations
```

Removing symlink

```shell
unlink server/src/main/resources/myCustomizations
```
