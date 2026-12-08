import I18n from "../locale/I18n";
import "./SharedMenu.scss"
import {Link} from "react-router";
import React, {useEffect, useState} from "react";
import {
    DropdownMenu,
    DropdownMenuContent,
    DropdownMenuGroup,
    DropdownMenuItem,
    DropdownMenuTrigger,
    Sidebar,
    SidebarContent,
    SidebarFooter,
    SidebarGroup,
    SidebarGroupContent,
    SidebarGroupLabel,
    SidebarHeader,
    SidebarMenu,
    SidebarMenuButton,
    SidebarMenuItem,
    SidebarSeparator
} from "@surfnet/curve-react";
import {useAppStore} from "../stores/AppStore";
import {accessUrl, allMenuGroups, mainMenuItems, withCrossAppParams} from "../utils/MenuItems";
import {CaretUpDownIcon, CheckIcon} from "@phosphor-icons/react";
import {menu as fetchMenu} from "../api";
import {persistOrganization, readRequestedOrganization, stripOrganizationParam} from "../utils/Organization";
import {UserMenu} from "./UserMenu";
import {OverridableComponent} from "../appCustomizations/CustomizationContext";
import logoUrl from "../icons/logo2.svg?url";
import {AccessActivation} from "./AccessActivation";

export const SharedMenu = () => {

    const user = useAppStore(state => state.user);
    const ACCESS_URL = accessUrl(useAppStore(state => state.config));

    //The menu model (visible items, organizations, current organization) is owned by SURF Access
    const [menuModel, setMenuModel] = useState({menuItems: [], organizations: []});

    useEffect(() => {
        fetchMenu(readRequestedOrganization())
            .then(res => {
                if (res?.currentOrganization?.id) {
                    //Store what Access resolved, so an unknown organizationId can't end up in storage
                    persistOrganization(res.currentOrganization.id);
                }
                stripOrganizationParam();
                setMenuModel(res || {menuItems: [], organizations: []});
                useAppStore.setState({menuItems: res?.menuItems || []});
            })
            .catch(() => {
                setMenuModel({menuItems: [mainMenuItems.invite], organizations: []});
                useAppStore.setState({menuItems: [mainMenuItems.invite]});
            });
    }, []);

    const organizations = menuModel.organizations || [];
    const currentOrganization = menuModel.currentOrganization || organizations[0];
    const canSwitchOrganization = organizations.length > 1;

    //External users unknown in Access only see the roles of Invite and are offered to activate SURF Access
    const unknownExternalUser = menuModel.unknownExternalUser === true;
    const visibleMenuItems = unknownExternalUser ? [mainMenuItems.invite] : (menuModel.menuItems || []);
    const visibleGroups = allMenuGroups
        .map(group => ({...group, items: group.items.filter(item => visibleMenuItems.includes(item.name))}))
        .filter(group => group.items.length > 0);
    const hrefFor = item => withCrossAppParams(`${ACCESS_URL}${item.path.replace("organizationId", currentOrganization?.id)}`);

    const organizationButtonContent = (
        <>
            <span className="organization-name">{currentOrganization?.name || user.schacHomeOrganization}</span>
            {canSwitchOrganization && <CaretUpDownIcon className="organization-caret"/>}
        </>
    );

    return (
        <Sidebar collapsible="icon">
            <SidebarHeader>
                <SidebarMenu>
                    <SidebarMenuItem>
                        <SidebarMenuButton size="lg" className="brand-button" render={
                            <a href={withCrossAppParams(`${ACCESS_URL}/`)} className="brand-logo">
                                <OverridableComponent appCustomizationReactNodeKey="appLogo">
                                    <img src={logoUrl} alt="SURF Access"/>
                                </OverridableComponent>
                            </a>
                        }/>
                    </SidebarMenuItem>
                </SidebarMenu>
                <SidebarSeparator/>
                <SidebarMenu>
                    <SidebarMenuItem>
                        {canSwitchOrganization ?
                            <DropdownMenu>
                                <DropdownMenuTrigger render={
                                    <SidebarMenuButton size="lg">
                                        {organizationButtonContent}
                                    </SidebarMenuButton>
                                }/>
                                <DropdownMenuContent align="start" className="organization-switch-content">
                                    <DropdownMenuGroup>
                                        {organizations.map(org =>
                                            <DropdownMenuItem key={org.id}
                                                              onClick={() => persistOrganization(org.id)}
                                                              render={
                                                                  <a href={withCrossAppParams(`${ACCESS_URL}/home`, org.id)}>
                                                                      <span className="organization-option-name">{org.name}</span>
                                                                      {currentOrganization?.id === org.id && <CheckIcon/>}
                                                                  </a>
                                                              }/>
                                        )}
                                    </DropdownMenuGroup>
                                </DropdownMenuContent>
                            </DropdownMenu> :
                            <SidebarMenuButton size="lg" className="organization-name-static">
                                {organizationButtonContent}
                            </SidebarMenuButton>}
                    </SidebarMenuItem>
                </SidebarMenu>
                <SidebarSeparator/>
            </SidebarHeader>
            <SidebarContent>
                {visibleGroups.map((group, index) =>
                    <SidebarGroup key={index} className={group.className}>
                        {group.label &&
                            <SidebarGroupLabel>{I18n.t(`navigation.${group.label}`)}</SidebarGroupLabel>}
                        <SidebarGroupContent>
                            <SidebarMenu>
                                {group.items.map(item =>
                                    <SidebarMenuItem key={item.name}>
                                        <SidebarMenuButton isActive={item.name === mainMenuItems.invite}
                                                           render={item.internal ?
                                                               <Link to={item.path}>
                                                                   <item.Logo/>
                                                                   <span>{I18n.t(`navigation.${item.name}`)}</span>
                                                               </Link> :
                                                               <a href={hrefFor(item)}>
                                                                   <item.Logo/>
                                                                   <span>{I18n.t(`navigation.${item.name}`)}</span>
                                                               </a>}/>
                                    </SidebarMenuItem>
                                )}
                            </SidebarMenu>
                        </SidebarGroupContent>
                    </SidebarGroup>
                )}
                {unknownExternalUser && <AccessActivation accessUrl={ACCESS_URL}/>}
            </SidebarContent>
            <SidebarFooter>
                <SidebarMenu>
                    <SidebarMenuItem>
                        <UserMenu user={user} variant="sidebar" organizationName={currentOrganization?.name}/>
                    </SidebarMenuItem>
                </SidebarMenu>
            </SidebarFooter>
        </Sidebar>
    );
}
