import React from "react";
import "./BreadCrumb.scss";
import {useAppStore} from "../stores/AppStore";
import {Link} from "react-router";
import {isEmpty} from "../utils/Utils";
import I18n from "../locale/I18n";
import DOMPurify from "dompurify";
import {
    Breadcrumb,
    BreadcrumbItem,
    BreadcrumbLink,
    BreadcrumbList,
    BreadcrumbPage,
    BreadcrumbSeparator
} from "@surfnet/curve-react";
import {HouseIcon} from "@phosphor-icons/react";

export const BreadCrumb = () => {

    const paths = useAppStore(state => state.breadcrumbPath);
    const clearFlash = useAppStore(state => state.clearFlash);

    const config = useAppStore(state => state.config);

    const current = (paths || []).filter(p => !isEmpty(p));
    if (isEmpty(current)) {
        return <div/>;
    }
    //When SURF Access is connected Invite is only one of its apps, so every breadcrumb starts with the Roles root
    const prefixed = config.accessMenuEnabled !== false;
    const rolesRoot = {path: "/", value: I18n.t("tabs.roles")};
    //The Home crumb stays first, the Roles root comes right after it
    const startsWithHome = current[0].path === "/home";
    const withRoot = !prefixed ? current :
        startsWithHome ? [current[0], rolesRoot, ...current.slice(1)] : [rolesRoot, ...current];
    //Home > Roles > Roles (the Roles tab) would repeat itself, so the last one is dropped
    const last = withRoot[withRoot.length - 1];
    const items = (prefixed && withRoot.length > 1 && !last.path && last.value === rolesRoot.value) ?
        withRoot.slice(0, -1) : withRoot;

    const label = p => <span dangerouslySetInnerHTML={{__html: DOMPurify.sanitize(p.value)}}/>;

    return (
        <Breadcrumb aria-label="breadcrumbs">
            <BreadcrumbList>
                {items.map((p, i) => {
                    const isLast = i === items.length - 1;
                    const isHome = i === 0 && p.path === "/home";
                    return (
                        <React.Fragment key={i}>
                            {i !== 0 && <BreadcrumbSeparator/>}
                            <BreadcrumbItem>
                                {(!isLast && p.path) ?
                                    <BreadcrumbLink render={<Link to={p.path} onClick={() => clearFlash()}/>}>
                                        {isHome ?
                                            <HouseIcon aria-label={DOMPurify.sanitize(p.value)}/> : label(p)}
                                    </BreadcrumbLink> :
                                    <BreadcrumbPage>{label(p)}</BreadcrumbPage>}
                            </BreadcrumbItem>
                        </React.Fragment>
                    );
                })}
            </BreadcrumbList>
        </Breadcrumb>
    );
}
