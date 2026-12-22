import React from "react";
import "./RoleCard.scss";
import Logo from "./Logo";
import I18n from "../locale/I18n";
import {Badge} from "@surfnet/curve-react";
import {ArrowRightIcon} from "@phosphor-icons/react";
import {isEmpty, sanitizeURL} from "../utils/Utils";

const launchUrl = landingPage => {
    if (isEmpty(landingPage)) {
        return null;
    }
    try {
        return sanitizeURL(landingPage);
    } catch {
        return null;
    }
}

//The whole card is a link to the landing page of the application, if there is one
export const RoleCard = ({application, isNew = false}) => {
    const href = launchUrl(application.landingPage);

    const content = (
        <>
            <Logo src={application.logo} alt={application.name} className="provider"/>
            <div className="application-info">
                <div className="application-title">
                    <div className="application-name">
                        <h3>{application.name}</h3>
                        {isNew && <Badge variant="info">{I18n.t("proceed.new")}</Badge>}
                    </div>
                    {href && <span className="open-link">
                        {I18n.t("proceed.launch")}
                        <ArrowRightIcon aria-hidden="true"/>
                    </span>}
                </div>
                <p className="organisation">{application.organisation}</p>
                <p className="description">{application.description}</p>
            </div>
        </>
    );

    if (href) {
        return <a className="application-card clickable" href={href}>{content}</a>;
    }
    return <div className="application-card">{content}</div>;
}
