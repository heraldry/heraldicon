(ns heraldicon.frontend.privacy
  (:require
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.title :as title]
   [re-frame.core :as rf]
   [reitit.frontend.easy :as reife]))

(defn- text []
  [:<>
   [:p "Heraldicon is free to use, and the code that draws the arms is "
    [:a {:href "https://github.com/heraldry/heraldicon" :target "_blank"} "open source"]
    ". The site is provided as is: it comes without a guarantee that it stays available or that "
    "stored content is never lost, so keep a copy of the work that matters to you."]
   [:p "This page says what the site stores about you, who can see it, and how you can delete it."]

   [:h3 "Your account"]
   [:ul
    [:li "Your username, which is public."]
    [:li "Your email address, which is never shown to other users."]
    [:li "Your password, as a one-way hash (Argon2). Nobody can read the password itself."]
    [:li "Your avatar, if you upload one. It is public."]
    [:li "When you registered, and which version of the "
     [:a {:href (reife/href :route.terms/main nil nil)} "terms of use"]
     " you accepted and when."]
    [:li "Your favourites, and the reports you file about other content."]
    [:li "Warnings and bans, if the moderation ever issued any."]]
   [:p "When you log in, the site creates a session and stores its id in a cookie and in your "
    "browser's local storage. The server keeps the session with the time of its last use until "
    "you log out. Your browser's local storage also holds a few settings, such as language and "
    "dark mode."]
   [:p "Your email address is used for the confirmation code, for password resets and for "
    "notices from the moderation. There is no newsletter."]

   [:h3 "Your content"]
   [:ul
    [:li "The site stores the charges, arms, ribbons and collections you create, with their "
     "names, descriptions, tags and attribution."]
    [:li "Every change creates a new version. Earlier versions stay available: to you if the "
     "content is private, to everyone if it is public."]
    [:li "Public content is visible to everyone, together with your username."]
    [:li "Private content is visible only to you and to the admins. Currently the developer "
     "of the site is the only admin."]
    [:li "All content, private content included, can be checked against the content rules in the "
     "terms of use."]]

   [:h3 "No tracking"]
   [:ul
    [:li "The site has no analytics, no advertising and no tracking cookies. The session cookie "
     "is the only cookie."]
    [:li "The server logs the IP address of each request. The logs are deleted regularly. "
     "They are only used to investigate bugs or abuse of the site."]
    [:li "Registration, confirmation codes and password resets also record the IP address and "
     "the email address for a short time, to limit the number of requests."]
    [:li "When the site hits an error in your browser, it sends an error report to Sentry: the "
     "error message, the address of the page and your browser type. The report carries no "
     "account data."]]

   [:h3 "Other services involved"]
   [:ul
    [:li "Amazon Web Services hosts the site, its database, its files and its backups."]
    [:li "Brevo delivers the emails. It receives your email address and the message."]
    [:li "Sentry collects the error reports. Your browser loads Sentry's script from Sentry's "
     "servers, so Sentry, a company in the USA, sees your IP address."]
    [:li "Ko-fi serves the image of the support button in the header, and Discord serves the "
     "widget on the contact page. Both see your IP address when your browser loads them."]]

   [:h3 "AI use"]
   [:ul
    [:li "Since October 2026 an AI assistant helps with the development of the site."]
    [:li "At times an AI assistant also helps to check content against the content rules. In "
     "those cases it sees the content, private content included, and its names, but no "
     "usernames or email addresses."]
    [:li "Neither the site in your browser nor the server runs any automated AI processing, "
     "and the operation of the site sends no user data to an AI."]]

   [:h3 "Deleting content"]
   [:p "You can delete your content at any time, which removes all its versions."]
   [:p "One exception: a charge or ribbon that arms still use is not deleted, so that those arms "
    "don't break. It moves to a neutral system account instead. Its description and tags are "
    "removed; its name, image and attribution remain."]

   [:h3 "Deleting your account"]
   [:p "To delete your account, send an email from the account's address to "
    "oliver [at] heraldicon.org. There is no button for this yet."]
   [:p "The deletion removes your account, your sessions, your favourites and all your content, "
    "with the exception described above. Reports you filed remain without a link to you. "
    "Database backups still contain your data until they expire."]

   [:p [:em "Last updated in December 2026"]]])

(defn view []
  (rf/dispatch [::title/set :string.privacy/title])
  [:div {:style {:padding "10px 20px"
                 :max-width "45em"
                 :margin "auto"}}
   [:h2 [tr :string.privacy/title]]
   [text]])
