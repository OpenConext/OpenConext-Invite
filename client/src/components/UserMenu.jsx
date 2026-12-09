import I18n from "../locale/I18n";
import React from "react";
import "./UserMenu.scss";
import {Link, useNavigate} from "react-router";
import {
    Button,
    DropdownMenu,
    DropdownMenuContent,
    DropdownMenuGroup,
    DropdownMenuItem,
    DropdownMenuLabel,
    DropdownMenuSeparator,
    DropdownMenuTrigger,
    SidebarMenuButton
} from "@surfnet/curve-react";
import {CaretDownIcon, CaretRightIcon, UserCircleIcon} from "@phosphor-icons/react";
import {useAppStore} from "../stores/AppStore";
import {logout} from "../api";
import {markExplicitLogout} from "../utils/Login";
import {highestAuthority} from "../utils/UserRole";
import {accessUrl, withCrossAppParams} from "../utils/MenuItems";

//variant sidebar: rendered in the footer of the sidebar, the menu opens to the right. Variant header: top right.
export const UserMenu = ({user, variant = "header", organizationName}) => {
    const inSidebar = variant === "sidebar";
    const navigate = useNavigate();
    const clearFlash = useAppStore(state => state.clearFlash);
    const config = useAppStore(state => state.config);
    //When SURF Access is connected (config.access-menu-enabled) the profile lives in Access (config.access-url)
    const accessProfileUrl = config.accessMenuEnabled !== false && accessUrl(config) ? withCrossAppParams(`${accessUrl(config)}/profile`) : null;

    const roleName = I18n.t(`access.${highestAuthority(user, false)}`);

    const logoutUser = () => {
        logout().then(() => {
            //The sidebar and header are only for authenticated users, so switch to the public layout directly
            markExplicitLogout();
            useAppStore.setState(() => ({authenticated: false, user: {}, impersonator: null, breadcrumbPath: []}));
            //When SURF Access is connected the user lands on the home page of Access, after being logged out in Invite
            if (config.accessMenuEnabled !== false && accessUrl(config)) {
                //Access runs on another domain, so it's told via the url to end its own session as well and to not
                //sign the user in again through SSO
                window.location.href = withCrossAppParams(`${accessUrl(config)}/home`, null, {logout: "true"});
            } else {
                navigate("/login");
            }
        });
    }

    const link = (to, label) =>
        <DropdownMenuItem render={<Link to={to} onClick={() => clearFlash()}>{label}</Link>}/>;

    return (
        <DropdownMenu>
            <DropdownMenuTrigger render={inSidebar ?
                <SidebarMenuButton size="lg" className="user-menu-trigger">
                    <UserCircleIcon className="user-menu-icon"/>
                    <span className="user-menu-textual">
                        <span className="user-menu-name">{user.name}</span>
                        <span className="user-menu-organization">{organizationName || roleName}</span>
                    </span>
                    <CaretRightIcon className="user-menu-caret"/>
                </SidebarMenuButton> :
                <Button variant="ghost" className="user-menu-trigger user-menu-trigger-header">
                    <span className="user-menu-textual">
                        <span className="user-menu-name">{user.name}</span>
                        <span className="user-menu-organization">{roleName}</span>
                    </span>
                    <CaretDownIcon/>
                </Button>
            }/>
            <DropdownMenuContent side={inSidebar ? "right" : "bottom"} align="end" className="user-menu-content">
                <DropdownMenuGroup>
                    <DropdownMenuLabel>
                        <span className="user-menu-name">{user.name}</span>
                        <span className="user-menu-organization">{roleName}</span>
                    </DropdownMenuLabel>
                </DropdownMenuGroup>
                <DropdownMenuSeparator/>
                {accessProfileUrl ?
                    <DropdownMenuItem render={<a href={accessProfileUrl}>{I18n.t("header.links.profile")}</a>}/> :
                    link("/profile", I18n.t("header.links.profile"))}
                {user.superUser && link("/system", I18n.t("header.links.system"))}
                <DropdownMenuItem onClick={logoutUser}>
                    {I18n.t("header.links.logout")}
                </DropdownMenuItem>
            </DropdownMenuContent>
        </DropdownMenu>
    );
}
