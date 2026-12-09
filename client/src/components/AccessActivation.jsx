import React, {useState} from "react";
import {Button, useSidebar} from "@surfnet/curve-react";
import {SparkleIcon} from "@phosphor-icons/react";
import I18n from "../locale/I18n";
import {AccessOrganizationDialog} from "./AccessOrganizationDialog";
import "./AccessActivation.scss";

// Rendered in the sidebar for external (eduID) users that are not known in SURF Access. Activating SURF Access
// starts with choosing an organization, after which the user continues in Access.
export const AccessActivation = ({accessUrl}) => {

    const {state} = useSidebar();
    const [showDialog, setShowDialog] = useState(false);

    if (state === "collapsed") {
        return null;
    }

    return (
        <div className="access-activation">
            <div className="access-activation-card">
                <div className="access-activation-header">
                    <SparkleIcon/>
                    <span>{I18n.t("accessActivation.title")}</span>
                </div>
                <p>{I18n.t("accessActivation.info")}</p>
                <Button variant="secondary" onClick={() => setShowDialog(true)}>
                    {I18n.t("accessActivation.activate")}
                </Button>
            </div>
            {showDialog && <AccessOrganizationDialog accessUrl={accessUrl} close={() => setShowDialog(false)}/>}
        </div>
    );
}
