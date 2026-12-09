import React, {useEffect, useRef, useState} from "react";
import {Button, Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle, Spinner} from "@surfnet/curve-react";
import {BuildingsIcon, CaretRightIcon} from "@phosphor-icons/react";
import I18n from "../locale/I18n";
import {accessOrganizations} from "../api";
import {isEmpty} from "../utils/Utils";
import {withCrossAppParams} from "../utils/MenuItems";
import "./AccessOrganizationDialog.scss";

// The url that starts the landing flow in SURF Access. Access sends unauthenticated users through SSO first and
// lands them on /landing, where they can choose the organization to join. The organizationGuid is a hint for Access.
export const accessLandingUrl = (accessUrl, organizationGuid) => {
    const url = withCrossAppParams(`${accessUrl}/landing`);
    return organizationGuid ? `${url}&organizationGuid=${encodeURIComponent(organizationGuid)}` : url;
}

const organizationName = organization =>
    organization[`name:${I18n.locale}`] || organization["name:en"] || organization["name:nl"];

export const AccessOrganizationDialog = ({accessUrl, close}) => {

    const [loading, setLoading] = useState(true);
    const [organizations, setOrganizations] = useState([]);
    const contentRef = useRef(null);

    useEffect(() => {
        accessOrganizations()
            .then(res => setOrganizations(res || []))
            .catch(() => setOrganizations([]))
            .finally(() => setLoading(false));
    }, []);

    const noOrganizations = !loading && isEmpty(organizations);

    const navigateToAccess = organizationGuid => window.location.href = accessLandingUrl(accessUrl, organizationGuid);

    return (
        <Dialog open={true} onOpenChange={open => !open && close()}>
            {/* Focus the dialog itself: focusing the first control would draw a focus ring around the "other organisation" link */}
            <DialogContent ref={contentRef} initialFocus={contentRef} showCloseButton={false}
                           className="access-organization-dialog">
                <DialogHeader>
                    <DialogTitle>{I18n.t(`accessActivation.${noOrganizations ? "noOrganizationsTitle" : "chooseOrganization"}`)}</DialogTitle>
                </DialogHeader>
                <p>{I18n.t(`accessActivation.${noOrganizations ? "noOrganizationsInfo" : "chooseOrganizationInfo"}`)}</p>
                {loading && <Spinner/>}
                {(!loading && !isEmpty(organizations)) &&
                    <section className="access-organizations">
                        <p className="found">{I18n.t("accessActivation.found")}</p>
                        {organizations.map(organization =>
                            <button key={organization.manageIdentifier}
                                    type="button"
                                    className="access-organization"
                                    onClick={() => navigateToAccess(organization.organizationGUID)}>
                                <span className="access-organization-logo">
                                    {organization.logo ? <img src={organization.logo} alt=""/> : <BuildingsIcon/>}
                                </span>
                                <span className="access-organization-info">
                                    <span className="name">{organizationName(organization)}</span>
                                    <span className="count">
                                        {organization.roleCount > 0 && I18n.t(`accessActivation.${organization.roleCount === 1 ? "roleCount" : "rolesCount"}`,
                                            {count: organization.roleCount})}
                                    </span>
                                </span>
                                <CaretRightIcon className="caret"/>
                            </button>)}
                    </section>}
                {!noOrganizations && <div className="other-organization">
                    <span>{I18n.t("accessActivation.or")}</span>
                    <Button variant="link" onClick={() => navigateToAccess(null)}>
                        {I18n.t("accessActivation.otherOrganization")}
                    </Button>
                </div>}
                <DialogFooter>
                    <Button variant="outline" onClick={close}>
                        {I18n.t("accessActivation.cancel")}
                    </Button>
                    {noOrganizations &&
                        <Button onClick={() => navigateToAccess(null)}>
                            {I18n.t("accessActivation.continueToAccess")}
                        </Button>}
                </DialogFooter>
            </DialogContent>
        </Dialog>
    );
}
