(ns heraldicon.frontend.terms
  (:require
   [com.wsscode.async.async-cljs :refer [<? go-catch]]
   [heraldicon.entity.terms :as terms]
   [heraldicon.frontend.api :as api]
   [heraldicon.frontend.dark-mode :as dark-mode]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.message :as message]
   [heraldicon.frontend.title :as title]
   [heraldicon.frontend.user.session :as session]
   [re-frame.core :as rf]
   [reagent.core :as r]
   [taoensso.timbre :as log]))

(defn- text []
  [:<>
   [:p "Heraldicon is a tool for heraldry and vexillology. These rules apply to everything stored "
    "on the site, public or private: charges, arms, ribbons, collections, names, descriptions and "
    "usernames."]

   [:h3 "Not permitted"]
   [:ol
    [:li "Symbols of National Socialist organisations and their imitations, in any form, "
     "orientation or context. This includes the swastika, SS runes and the SS death's head. "
     "Historical, religious or fictional use is no exception."]
    [:li "Symbols of other organisations banned in Germany."]
    [:li "Symbols that also have an innocent heraldic history, such as the Wolfsangel, the Othala "
     "rune or the Celtic cross, when the design or its context points to extremist use."]
    [:li "Content that promotes hatred against groups of people, glorifies violence or crimes, or "
     "harasses or mocks individuals."]
    [:li "Content that infringes copyright or a licence, or that carries a false attribution."]
    [:li "Spam."]
    [:li "Pornographic content: depictions of sexual acts and sexualised nudity. Nudity as "
     "heraldry has always shown it is permitted."]]
   [:p "The operator may exempt an established emblem, for instance of a state or a religious "
    "community, that contains such a symbol as a minor part, or a religious symbol in its "
    "traditional form, when nothing in the content or its context points to National Socialist "
    "use. He decides case by case, and no claim to an exemption exists."]
   [:p "The examples are not exhaustive. The operator decides at his discretion whether content "
    "fits the site."]

   [:h3 "What happens"]
   [:ul
    [:li "The operator blocks content that breaks these rules. Blocked content is no longer "
     "shown or rendered, including inside other users' arms and collections. The author receives "
     "an email with the reason."]
    [:li "A second violation leads to a final warning."]
    [:li "A further violation leads to a ban of the account."]
    [:li "A severe or evidently deliberate violation leads to a ban without warning."]]
   [:p {:style {:color "#d40"
                :font-weight "bold"}}
    "These rules took effect in December 2026, and existing content is being checked against "
    "them. Content uploaded before then is blocked if it breaks the rules, but the block does not "
    "count as a violation. Nobody is warned or banned for content that predates the rules."]
   [:p "A ban does not remove a user's other content. Banned users can still ask for deletion of "
    "their account and data."]

   [:h3 "Reporting"]
   [:p "Logged-in users can report content with the flag button on its page. "
    "Anyone can report content by email to moderation [at] heraldicon.org. You can answer a "
    "blocking notice by replying to it."]

   [:p [:em "Version " terms/current-version]]])

(defn view []
  (rf/dispatch [::title/set :string.terms/title])
  [:div {:style {:padding "10px 20px"
                 :max-width "45em"
                 :margin "auto"}}
   [:h2 [tr :string.terms/title]]
   [text]])

(rf/reg-fx ::accept
  (fn [[session-data]]
    (go-catch
     (try
       (let [{:keys [terms-version]} (<? (api/call :accept-terms
                                                   {:version terms/current-version}
                                                   session-data))]
         (rf/dispatch [::message/clear ::id])
         (rf/dispatch [::session/terms-accepted terms-version]))
       (catch :default e
         (log/error e "accepting terms failed")
         (rf/dispatch [::message/set-error ::id (:message (ex-data e))]))))))

(rf/reg-event-fx ::accept
  (fn [{:keys [db]} _]
    {::accept [(session/data-from-db db)]}))

(defn- scrollable-text
  "The terms in a bordered box, with a hint at its bottom while there is more
  to scroll to."
  []
  (let [at-end? (r/atom false)]
    (fn []
      [:div.terms-scroll-area
       {:on-scroll (fn [event]
                     (let [element (.-target event)]
                       (reset! at-end? (<= (- (.-scrollHeight element)
                                              (.-scrollTop element)
                                              (.-clientHeight element))
                                           8))))}
       [:div.terms-scroll-content
        [text]]
       (when-not @at-end?
         [:div.terms-scroll-hint
          [:i.fas.fa-chevron-down]])])))

(defn acceptance-prompt []
  (when @(rf/subscribe [::session/terms-acceptance-required?])
    [:<>
     [:div.modal-background {:style {:z-index 1500}}]
     [:div.modal.dialog {:class (dark-mode/class)
                         :translate "no"
                         :style {:z-index 1501
                                 :top "50%"
                                 :width "min(600px, 90vw)"}}
      [:div.modal-header [tr :string.terms/title]]
      [:div.modal-content
       [message/display ::id]
       [:p {:style {:margin-top 0}}
        [tr :string.terms/acceptance-prompt]]
       [scrollable-text]
       [:div {:style {:text-align "right"
                      :margin-top "10px"}}
        [:button.button {:style {:margin-right "5px"}
                         :type "button"
                         :on-click #(rf/dispatch [::session/logout])}
         [tr :string.menu/logout]]
        [:button.button.primary {:type "button"
                                 :on-click #(rf/dispatch [::accept])}
         [tr :string.button/accept]]]]]]))
