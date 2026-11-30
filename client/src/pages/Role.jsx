import {Spinner} from "@surfnet/curve-react";
import {InfoTooltip} from "../components/InfoTooltip";
import {
    ChalkboardTeacherIcon as InstitutionAdminIcon,
    ChatCircleSlashIcon as SvgAllowanceNoTalking,
    DatabaseIcon as CrmIcon
} from "@phosphor-icons/react";
import React, {useEffect, useState} from "react";
import {institutionAdminsbyRole, managersByRoleId, roleByID, searchInvitations, searchUserRolesByRoleId} from "../api";
import I18n from "../locale/I18n";
import "./Role.scss";
import {useNavigate, useParams} from "react-router";
import {useAppStore} from "../stores/AppStore";
import {UnitHeader} from "../components/UnitHeader";
import WebsiteIcon from "../icons/network-information.svg";
import PersonIcon from "../icons/persons.svg";
import PolicyIcon from "@surfnet/sds/icons/illustrative-icons/lock.svg";
import {allowedToEditRole, AUTHORITIES, highestAuthority, isUserAllowed, urnFromRole} from "../utils/UserRole";
import Tabs from "../components/Tabs";
import {Page} from "../components/Page";
import {UserRoles} from "../tabs/UserRoles";
import {Invitations} from "../tabs/Invitations";
import ClipBoardCopy from "../components/ClipBoardCopy";
import {deriveApplicationAttributes} from "../utils/Manage";
import DOMPurify from "dompurify";
import {UnitHeaderInviter} from "../components/UnitHeaderInviter";
import {isEmpty, splitListSemantically} from "../utils/Utils";
import {deriveExpirationDate, shortDateFromEpoch} from "../utils/Date";
import {SearchGroupContext} from "../utils/SearchGroupContext";
import Applications from "../tabs/Applications";

export const Role = () => {
    const {id, tab = "users"} = useParams();
    const navigate = useNavigate();
    const {user, config, clearFlash, setFlash} = useAppStore(state => state);
    const [role, setRole] = useState({});
    const [userRole, setUserRole] = useState({});
    const [loading, setLoading] = useState(true);
    const [currentTab, setCurrentTab] = useState(tab);
    const [counts, setCounts] = useState({});
    const [managerEmails, setManagerEmails] = useState([]);
    const [institutionAdmins, setInstitutionAdmins] = useState([]);

    useEffect(() => {
            const isInviter = highestAuthority(user) === AUTHORITIES.INVITER;
            const paths = isInviter ? [
                {path: "/inviter", value: I18n.t("tabs.home")},
                {path: `/roles/${role.id}`, value: role.name},
                {value: I18n.t(`tabs.${currentTab}`)}
            ] : [
                {path: "/home", value: I18n.t("tabs.home")},
                {path: "/home/roles", value: I18n.t("tabs.roles")},
                {path: `/roles/${role.id}`, value: role.name},
                {value: I18n.t(`tabs.${currentTab}`)}
            ]
            useAppStore.setState({
                breadcrumbPath: paths
            });
        },
        [user, currentTab, role])

    useEffect(() => {
        if (!isUserAllowed(AUTHORITIES.INVITER, user)) {
            navigate("/404");
            return;
        }
        Promise.all([roleByID(id, false), institutionAdminsbyRole(id)])
            .then(results => {
                const res = results[0];
                deriveApplicationAttributes(res, I18n.locale, I18n.t("roles.multiple"), I18n.t("forms.and"))
                setRole(res);
                setInstitutionAdmins(results[1]);
                const isInviter = highestAuthority(user) === AUTHORITIES.INVITER;
                if (isInviter) {
                    managersByRoleId(id).then(emails => setManagerEmails(emails));
                }
                const tabNames = ["guests", "invitations", ...(isEmpty(res.crmRoleId) ? ["maintainers"] : []), "applications"];
                loadCounts(res);
                //Ensure the URL always reflects the actually active tab - even the default one - so a tab
                //switch always results in a distinct, stable URL (see Home.jsx for the same pattern)
                const resolvedTab = tabNames.includes(currentTab) ? currentTab : tabNames[0];
                setCurrentTab(resolvedTab);
                navigate(`/roles/${id}/${resolvedTab}`, {replace: true});
                if (res.unknownInManage) {
                    setFlash(I18n.t("roles.unknownInManageDisabled"), "error");
                }
                setLoading(false);
                setUserRole((user.userRoles || []).find(ur => ur.role.id === res.id));

            })
            .catch(() => navigate("/"))

    }, [id]);// eslint-disable-line react-hooks/exhaustive-deps

    //The number of items per tab, fetched as the total of a page with a single element
    const loadCounts = roleToCount => {
        const single = {pageNumber: 0, pageSize: 1};
        const promises = [
            searchUserRolesByRoleId(roleToCount.id, true, {...single}),
            searchInvitations(roleToCount.id, {...single})
        ];
        if (isEmpty(roleToCount.crmRoleId)) {
            promises.push(searchUserRolesByRoleId(roleToCount.id, false, {...single}));
        }
        Promise.all(promises).then(pages => setCounts({
            guests: pages[0].totalElements,
            invitations: pages[1].totalElements,
            maintainers: pages[2] ? pages[2].totalElements : null,
            applications: (roleToCount.applicationMaps || []).filter(app => !isEmpty(app)).length
        }));
    }

    const tabLabel = (key, name) => {
        const count = counts[name];
        return `${I18n.t(`tabs.${key}`)}${count === undefined || count === null ? "" : ` (${count})`}`;
    }

    const tabs = isEmpty(role) || isEmpty(role.id) ? [] : [
        <Page key="guests"
              name="guests"
              label={tabLabel("guestRoles", "guests")}>
            <UserRoles role={role}
                       guests={true}
            />
        </Page>,
        <Page key="invitations"
              name="invitations"
              label={tabLabel("allPendingInvitations", "invitations")}>
            <Invitations role={role}/>
        </Page>,
        isEmpty(role.crmRoleId) ? <Page key="maintainers"
                                        name="maintainers"
                                        label={tabLabel("userRoles", "maintainers")}>
            <UserRoles role={role}
                       guests={false}
            />
        </Page> : null,
        <Page key="applications"
              name="applications"
              label={tabLabel("applications", "applications")}>
            <Applications role={role}/>
        </Page>
    ].filter(t => t !== null);

    const separator = (role, index) => {
        const l = role.applicationMaps.length;
        if (index === (l - 1)) {
            return "";
        }
        if (index === (l - 2)) {
            return ` ${I18n.t("forms.and")} `
        }
        return ", ";
    }

    const landingPages = role => {
        return role.applicationMaps
            .filter(m => !isEmpty(m) && !m.unknown)
            .map((m, index) => {
                const name = m[`name:${I18n.locale}`] || m["name:en"];
                const orgName = m[`OrganizationName:${I18n.locale}`] || m["OrganizationName:en"];
                const landingPage = role.applicationUsages.find(au => au.application.manageId === m.id).landingPage;
                return (
                    <span key={index}>
                        <a href={landingPage} target="_blank" rel="noreferrer">{`${name}`}</a>
                        {`${orgName ? " (" + orgName + ")" : ""}`}
                        {separator(role, index)}
                    </span>
                );
            })
    }

    const policyKey = policy => {
        if (!policy.active) {
            return "role.policyInactive";
        }
        if (policy.autoManaged) {
            return policy.containsRole ? "role.policyAutoManagedIncluded" : "role.policyAutoManaged";
        }
        return "role.policyManual";
    }

    const policies = role => {
        return (role.applicationMaps || [])
            .filter(m => !isEmpty(m) && !m.unknown && !isEmpty(m.policies))
            .map(m => m.policies.map(policy => ({
                ...policy,
                application: m[`name:${I18n.locale}`] || m["name:en"]
            })))
            .flat();
    }

    const getActions = () => {
        const actions = [];
        if (allowedToEditRole(user, role) && isEmpty(role.crmRoleId)) {
            actions.push({
                name: I18n.t("forms.edit"),
                secondary: true,
                perform: () => {
                    clearFlash();
                    navigate(`/role/${role.id}`)
                }
            });
        }
        if (highestAuthority(user) === AUTHORITIES.INVITER && isEmpty(role.crmRoleId)) {
            actions.push({
                name: I18n.t("invitations.newGuest"),
                perform: () => navigate(`/invitation/new?maintainer=false`, {state: role.id})
            });
        }
        return actions;
    }

    const tabChanged = name => {
        setCurrentTab(name);
        //Items might have been added or removed in the tab we are leaving
        loadCounts(role);
        navigate(`/roles/${role.id}/${name}`);
    }

    if (loading) {
        return <div className="loading-container"><Spinner className="size-8"/></div>
    }

    const logo = role.logo;
    const urn = urnFromRole(config.groupUrnPrefix, role);
    const isInviter = highestAuthority(user) === AUTHORITIES.INVITER;
    const showCrm = user.superUser || user.institutionAdmin;
    return (
        <div className="mod-role">
            {isInviter &&
                <UnitHeaderInviter role={role}
                                   userRole={userRole}
                                   inviteAllowed={currentTab !== "maintainers" && !role.unknownInManage}
                                   managerEmails={managerEmails}/>}
            {!isInviter &&
                <UnitHeader obj={({...role, logo: logo})}
                            displayDescription={true}
                            actions={getActions()}
                            customAction={isEmpty(role.crmRoleId) ? null : <p className="badge-alert">
                                <SvgAllowanceNoTalking/> {I18n.t("role.crmRoleImmutable")}</p>}>
                    <div className={"urn-container"}>
                        <span>{I18n.t("role.copyUrn")}</span>
                        <ClipBoardCopy txt={urn}/>
                    </div>
                    <div className={"meta-data"}>
                        <div className={"meta-data-row"}>
                            <InstitutionAdminIcon/>
                            {isEmpty(institutionAdmins) && <span>
                                {I18n.t("role.noInstitutionAdmin")}
                            </span>}
                            {!isEmpty(institutionAdmins) && <span dangerouslySetInnerHTML={{
                                __html: DOMPurify.sanitize(I18n.t("role.institutionAdmin", {
                                    names: splitListSemantically(
                                        institutionAdmins.map(u => `<a href="mailto:${u.email}">${u.name}</a>`),
                                        I18n.t("forms.and"))
                                }))
                            }}/>}
                        </div>
                        <div className={"meta-data-row"}>
                            <PersonIcon/>
                            <span dangerouslySetInnerHTML={{
                                __html: DOMPurify.sanitize(I18n.t("role.userInfo", {
                                    nbr: role.userRoleCount,
                                    date: shortDateFromEpoch(deriveExpirationDate(role).getTime(), false)
                                }))
                            }}/>
                        </div>
                        {!role.unknownInManage &&
                            <div className={"meta-data-row"}>
                                <WebsiteIcon/>
                                <div>{landingPages(role)}</div>
                            </div>}
                        {role.unknownInManage &&
                            <div className="meta-data-row unknown-in-manage">
                                <span className="unknown-in-manage">{I18n.t("roles.unknownInManage")} </span>
                                <InfoTooltip tip={I18n.t("roles.unknownInManageToolTip")}/>
                            </div>}
                        {(config.autoPdpPolicy && !role.unknownInManage) && policies(role).map((policy, index) =>
                            <div className={"meta-data-row"} key={`policy-${index}`}>
                                <PolicyIcon/>
                                <span dangerouslySetInnerHTML={{
                                    __html: DOMPurify.sanitize(I18n.t(policyKey(policy), {
                                        name: policy.name,
                                        application: policy.application
                                    }))
                                }}/>
                            </div>)}
                        {(!isEmpty(role.crmRoleId) && showCrm) &&
                            <div className={"meta-data-row"}>
                                <CrmIcon/>
                                <div>{`CRM: ${role.crmRoleName} (${role.crmRoleAbbrevation})`}</div>
                            </div>
                        }
                    </div>
                </UnitHeader>}
            <div className="mod-role">
                <SearchGroupContext.Provider value={`role-${id}`}>
                    <Tabs activeTab={currentTab}
                          tabChanged={tabChanged}>
                        {tabs}
                    </Tabs>
                </SearchGroupContext.Provider>
            </div>
        </div>);
};
