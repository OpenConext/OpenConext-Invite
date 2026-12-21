import {Button} from "@surfnet/curve-react";
import React, {useEffect} from "react";
import I18n from "../locale/I18n";
import "./Inviter.scss";
import {useAppStore} from "../stores/AppStore";
import HappyLogo from "../icons/landing/undraw_startled_-8-p0r.svg?url";
import DOMPurify from "dompurify";
import {useNavigate} from "react-router";
import {InvitationRoleCard} from "../components/InvitationRoleCard";
import {activeUserRoles, AUTHORITIES} from "../utils/UserRole";

export const Inviter = () => {

    const {user} = useAppStore(state => state);
    const navigate = useNavigate();

    useEffect(() => {
            useAppStore.setState({
                breadcrumbPath: [
                    {path: "/inviter", value: I18n.t("tabs.home")}
                ]
            });
        },
        [])

    const renderUserRole = (role, index) => {
        const applicationMaps = role.applicationMaps;
        return (
            <InvitationRoleCard role={role}
                                index={index}
                                applicationMaps={applicationMaps}
                                key={index}
                                isNew={false}
            />
        )
    }

    return (
        <div className="mod-inviter">
            <div className="inviter-container">
                <div className="welcome-logo">
                    <img src={HappyLogo} alt={I18n.t("notFound.alt")}/>
                </div>
                <h2>{I18n.t("inviter.welcome", {name: user.name})}</h2>
                <div className={"info"}>
                    <span dangerouslySetInnerHTML={{__html: DOMPurify.sanitize(I18n.t("inviter.info"))}}/>
                </div>
                <div className={"actions"}>
                    <Button onClick={() => navigate("/invitation/new")}>{I18n.t("inviter.sendInvite")}</Button>
                </div>
                <h3 className={"sub-info"}>{I18n.t("inviter.manage")}</h3>
                {activeUserRoles(user)
                    .filter(userRole => userRole.authority !== AUTHORITIES.GUEST)
                    .sort((ur1, ur2) => ur1.role.name.localeCompare(ur2.role.name))
                    .map((userRole, index) => renderUserRole(userRole.role, index))}
            </div>
        </div>);
};
