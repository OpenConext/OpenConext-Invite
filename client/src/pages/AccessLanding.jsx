import React, {useEffect, useRef} from "react";
import {Button} from "@surfnet/curve-react";
import "./AccessLanding.scss";
import I18n from "../locale/I18n";
import {LanguageSwitcher} from "../components/LanguageSwitcher";
import {ThemeToggle} from "../components/ThemeToggle";
import {useAppStore} from "../stores/AppStore";
import {consumeExplicitLogout, login} from "../utils/Login";
import accessLogo from "../icons/logo2.svg?url";
import AccessLogoSvg from "../icons/logo2.svg";
import surfInviteLogo from "../icons/landing/access-landing/surf-invite.svg?url";
import arrow from "../icons/landing/access-landing/arrow.svg?url";

const features = ["publish", "activate", "manage"];

//Pre-login landing page for organizations that run Invite together with SURF Access (config.access-menu-enabled)
export const AccessLanding = () => {

    const config = useAppStore(state => state.config);
    const buttonRef = useRef();

    useEffect(() => {
        buttonRef.current?.focus();
    }, []);

    return (
        <div className="access-landing">
            <header className="access-landing-header">
                <div className="access-landing-content">
                    <AccessLogoSvg className="access-logo" role="img" aria-label="SURF Access"/>
                    <div className="header-actions">
                        <LanguageSwitcher/>
                        <ThemeToggle/>
                    </div>
                </div>
            </header>
            <section className="access-landing-hero">
                <div className="access-landing-content">
                    <div className="introduction">
                        <h1>{I18n.t("landing.access.title")}</h1>
                        <p>{I18n.t("landing.access.intro")}</p>
                        <Button ref={buttonRef} onClick={() => login(config, consumeExplicitLogout())}>
                            {I18n.t("landing.header.login")}
                        </Button>
                    </div>
                    <div className="illustration" aria-hidden="true">
                        <div className="block top"/>
                        <div className="block right"/>
                        <div className="block left"/>
                        <div className="block bottom"/>
                        <div className="card access">
                            <AccessLogoSvg/>
                        </div>
                        <img className="arrow" src={arrow} alt=""/>
                        <div className="card invite-card">
                            <div className="invite-logo">
                                <img src={surfInviteLogo} alt=""/>
                                <span>Invite</span>
                            </div>
                        </div>
                    </div>
                </div>
            </section>
            <section className="access-landing-features">
                <div className="access-landing-content">
                    <h2>{I18n.t("landing.access.featuresTitle")}</h2>
                    <div className="features">
                        {features.map(feature =>
                            <div className="feature" key={feature}>
                                <h3>{I18n.t(`landing.access.${feature}.title`)}</h3>
                                <p>{I18n.t(`landing.access.${feature}.info`)}</p>
                            </div>
                        )}
                    </div>
                </div>
            </section>
        </div>
    );
}
