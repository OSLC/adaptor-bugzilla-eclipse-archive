// Start of user code Copyright
/*
 * Copyright (c) 2020 Contributors to the Eclipse Foundation
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License 1.0 which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Simple
 */
// End of user code

package se.kth.md.it.bcm;


// spotless:off
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.ServletContextEvent;
import java.util.List;
import java.util.ArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.eclipse.lyo.oslc4j.core.model.ServiceProvider;
import org.eclipse.lyo.oslc4j.core.OSLC4JUtils;
import org.eclipse.lyo.oslc4j.core.model.AbstractResource;
import se.kth.md.it.bcm.servlet.ServiceProviderCatalogSingleton;
import se.kth.md.it.bcm.ServiceProviderInfo;
import se.kth.md.it.bcm.resources.BugzillaChangeRequest;
import se.kth.md.it.bcm.resources.ChangeRequest;
import se.kth.md.it.bcm.resources.Person;
import se.kth.md.it.bcm.resources.Type;

import org.eclipse.lyo.oslc4j.trs.server.TrsEventHandler;


// Start of user code imports
import jakarta.servlet.ServletException;
import jakarta.ws.rs.core.Response;

import java.io.*;
import java.net.URISyntaxException;
import java.util.*;

import jakarta.ws.rs.WebApplicationException;

import se.kth.md.it.bcm.bugzilla.Bug;
import se.kth.md.it.bcm.bugzilla.BugzillaArchive;
// End of user code
// spotless:on

// Start of user code pre_class_code
// End of user code

public class RestDelegate {

    private static final Logger log = LoggerFactory.getLogger(RestDelegate.class);

    
    @Inject TrsEventHandler trsEventHandler;
    @Inject ResourcesFactory resourcesFactory;
    // Start of user code class_attributes
	public static final String LYO_PRODUCT_NAME = "Lyo";
	public static final int LYO_PRODUCT_ID = 2;
	public final static String REALM = "Bugzilla";
	public static final String USER_DIR_PROPERTY = "user.dir";
	public static final String BUGZ_PROPERTIES_PATH = "/test/resources/bugz.properties";
	public static final String BUGZILLA_URI_KEY = "bugzilla_uri";
	public static final String BUGZILLA_URI_DEFAULT = "https://landfill.bugzilla.org/bugzilla-4.4-branch/";

	public static final String ADMIN_KEY = "admin";
	public static final String ADMIN_DEFAULT = "root@localhost";
	public static final String LATEST_STORE_UPDATE_KEY = "latestStoreUpdate";
	public static final String LATEST_STORE_UPDATE_DEFAULT = "1970-01-01T00:01:00Z";
	public static final String LAST_UPDATE_KEY = "lyo://store/lastUpdate";

	private static String bugzillaUri = null;
	private static String admin = null;
	private static Properties properties;
	private static Date lastStoreUpdate;
	// End of user code
    
    public RestDelegate() {
        log.trace("Delegate is initialized");
    }
    
    
    // Start of user code class_methods
	public static String getBugzillaUri() {
		return bugzillaUri;
    }

	public static String getAdmin() {
		return admin;
	}

	public BugzillaChangeRequest getBugzillaChangeRequestFromServer(HttpServletRequest httpServletRequest, final String bugId) {
		BugzillaChangeRequest aResource = null;
		try {
			Bug bug = RestDelegate.getBugById(httpServletRequest, bugId);
			if (bug != null) {
				aResource = fromBug(bug, httpServletRequest);
			}
		} catch (Exception e) {
			log.error("Failed to retrieve Bugzilla archive resources", e);
			throw new WebApplicationException(e, Response.Status.INTERNAL_SERVER_ERROR);
		}
		return aResource;
	}

	public BugzillaChangeRequest fromBug(Bug bug, HttpServletRequest httpServletRequest)
		throws URISyntaxException, UnsupportedEncodingException {
		BugzillaChangeRequest changeRequest = new BugzillaChangeRequest();
		changeRequest.setIdentifier(Integer.toString(bug.getID()));
		changeRequest.setTitle(bug.getSummary());
		changeRequest.setDescription(bug.getDescription());
		changeRequest.setStatus(bug.getStatus());

		String assignedTo = bug.getAssignedTo();
		if (assignedTo != null) {
			Person contributor = new Person();
			contributor.setName(bug.getAssignedToName() != null ? bug.getAssignedToName() : assignedTo);
			// We could also set Uri or other props if we had them. 
			// Ideally we construct a URI for the person, but for now a blank node or local resource is fine? 
			// The original code made a new Person() which implies a blank node/local resource if no URI is set.
			// However, Person constructor calls super() which is AbstractResource.
			// Let's keep it simple and just set the name.
			
			HashSet<Person> contributors = new HashSet<Person>();
			contributors.add(contributor);
			changeRequest.setContributor(contributors);
		}
		
		String reporterEmail = bug.getReporterEmail();
		if (reporterEmail != null) {
		    Person creator = new Person();
		    creator.setName(bug.getReporterName() != null ? bug.getReporterName() : reporterEmail);
		    
		    HashSet<Person> creators = new HashSet<Person>();
		    creators.add(creator);
		    changeRequest.setCreator(creators);
		}

		Date createdDate = bug.getCreationTime();
		changeRequest.setCreated(createdDate);

		Date modifiedDate = bug.getLastChangeTime();
		changeRequest.setModified(modifiedDate);

		changeRequest.setProduct(bug.getProduct());
		changeRequest.setComponent(bug.getComponent());

		String version = bug.getVersion();
		if (version != null) {
			changeRequest.setVersion(version);
		}

		changeRequest.setPriority(bug.getPriority());

		changeRequest.setPlatform(bug.getPlatform());
		changeRequest.setOperatingSystem(bug.getOperatingSystem());

		changeRequest.setAbout(resourcesFactory.constructURIForBugzillaChangeRequest(changeRequest.getIdentifier()));
		
		// Set discussedBy link to the comments collection only if there are actual discussion comments
		// (comment_count > 0 and non-private), aligning with UI filtering
		if (bug.getComments() != null && !bug.getComments().isEmpty()) {
			boolean hasDiscussionComments = bug.getComments().stream()
					.anyMatch(comment -> comment.getCommentCount() > 0 && !comment.isPrivate());
			if (hasDiscussionComments) {
				changeRequest.setDiscussedBy(resourcesFactory.constructLinkForBugzillaComments(changeRequest.getIdentifier()));
			}
		}

		String treatOpenAsAbandonedParam = httpServletRequest.getServletContext().getInitParameter("se.kth.md.it.bcm.bugzilla.treatOpenAsAbandoned");
		boolean treatOpenAsAbandoned = Boolean.parseBoolean(treatOpenAsAbandonedParam);

		if (treatOpenAsAbandoned) {
			String status = bug.getStatus();
			if ("NEW".equals(status) || "ASSIGNED".equals(status) || "REOPENED".equals(status)) {
				changeRequest.setClosed(true);
				changeRequest.setStatus("CLOSED");
				changeRequest.addSubject("Status: Abandoned");
			}
		}

		return changeRequest;
	}

	public List<BugzillaChangeRequest> changeRequestsFromBugList(final HttpServletRequest httpServletRequest, final List<Bug> bugList, final String serviceProviderId)
    {
    	List<BugzillaChangeRequest> results = new ArrayList<BugzillaChangeRequest>();

        for (Bug bug : bugList) {
        	BugzillaChangeRequest changeRequest = null;
        	try {
        		changeRequest = fromBug(bug, httpServletRequest);
        	} catch (Exception e) {
        		throw new WebApplicationException(e);
        	}

        	if (changeRequest != null) {
        		results.add(changeRequest);
        	}
        }
        return results;
    }

	public static List<Bug> getBugsByComponent(final HttpServletRequest httpServletRequest, final String componentId, int page, int limit) throws IOException, ServletException
    {
    	List<Bug> results=null;

		try {
			final String pageString = httpServletRequest.getParameter("page");

			if (null != pageString) {
				page = Integer.parseInt(pageString);
			}

			String targetComponent = null;
			String targetProduct = null;

			for(String p : BugzillaArchive.getInstance().getProducts()) {
			    for(String c : BugzillaArchive.getInstance().getComponents(p)) {
			        if(Integer.toString(c.hashCode()).equals(componentId)) {
			            targetComponent = c;
			            targetProduct = p;
			            break;
			        }
			    }
			    if(targetComponent != null) break;
			}

			if (targetComponent != null) {
			    results = BugzillaArchive.getInstance().getBugsByProductAndComponent(targetProduct, targetComponent);
			    results = slicePaging(results, page, limit);
			} else {
				results = new ArrayList<>();
			}
		} catch (Exception e) {
			log.error("Failed to retrieve Bugzilla archive resources", e);
			throw new WebApplicationException(e);
		}

    	return results;
    }

	public static Bug getBugById(final HttpServletRequest request, final String bugIdString) throws IOException, ServletException
	{
		int bugId = -1;
		Bug bug = null;

		try {
			bugId = Integer.parseInt(bugIdString);
			bug = BugzillaArchive.getInstance().getBug(bugId);
			if (bug == null) {
				throw new WebApplicationException(Response.Status.NOT_FOUND);
			}
		} catch (Exception e) {
			log.error("Failed to retrieve Bugzilla archive resources", e);
			throw new WebApplicationException(e);
		}

		return bug;
	}

	public static void loadBugzillaProperties() {
		final InputStream stream = RestDelegate.class.getResourceAsStream(
			"/bugz.properties");
		properties = loadBugzillaPropertiesFromStream(stream);
	}

	private static Properties loadBugzillaPropertiesFromStream(final InputStream
		propertyFilePath) {
		Properties props = new Properties();
		try {
			props.load(propertyFilePath);
		} catch (Exception e) {
			log.error("Failed to parse Bugzilla properties from stream");
		}
		return props;
	}

	public static void configureBugzillaInfo(final Properties props) {
		bugzillaUri = props.getProperty(BUGZILLA_URI_KEY, BUGZILLA_URI_DEFAULT);
		bugzillaUri = normalizeUri(bugzillaUri);
		admin = props.getProperty(ADMIN_KEY, ADMIN_DEFAULT);
		logConfigurationProperty(BUGZILLA_URI_KEY, RestDelegate.bugzillaUri);
		logConfigurationProperty(ADMIN_KEY, RestDelegate.admin);
	}

	private static void logConfigurationProperty(final String property, final String
		value) {
		log.info("Property {}='{}'", property, value);
	}

	private static String normalizeUri(String uri) {
		if (uri != null && uri.endsWith("/")) {
			return uri.substring(0, uri.length() - 1);
		}
		return uri;
	}

	private static ServiceProviderInfo[] getServiceProviderInfos()
	{
		var spInfos = new ArrayList<ServiceProviderInfo>();
		List<String> products = BugzillaArchive.getInstance().getProducts();

		for (String p : products) {
		    if (p.equalsIgnoreCase(LYO_PRODUCT_NAME)) {
		        List<String> components = BugzillaArchive.getInstance().getComponents(p);
		        for (String c : components) {
		            ServiceProviderInfo serviceProviderInfo = new ServiceProviderInfo();
		            serviceProviderInfo.name = c;
		            serviceProviderInfo.serviceProviderId = Integer.toString(c.hashCode());
		            spInfos.add(serviceProviderInfo);
		        }
		    }
		}
		return spInfos.toArray(new ServiceProviderInfo[0]);
	}

	private static <T> List<T> slicePaging(List<T> resources, int page, int limit) {
		if (limit <= 0) {
			return resources;
		}
		int fromIndex = page * limit;
		int limitIndex = fromIndex + limit + 1; // TODO: 2016-12-26 remove +1 workaround
		int toIndex = Math.min(limitIndex, resources.size());
		log.debug("Creating a slice [{},{}] on a list of {} elements", fromIndex, toIndex,
			resources.size());
		if (fromIndex >= resources.size()) {
		    return new ArrayList<>();
		}
		return new ArrayList<>(resources.subList(fromIndex, toIndex));
	}
	// End of user code

    //The methods contextInitializeServletListener() and contextDestroyServletListener() no longer exits
    //Migrate any user-specific code blocks to the class se.kth.md.it.bcm.servlet.ServletListener
    //Any user-specific code should be found in *.lost files.

    public static ServiceProviderInfo[] getServiceProviderInfos(HttpServletRequest httpServletRequest)
    {
        ServiceProviderInfo[] serviceProviderInfos = {};
        
        // Start of user code "ServiceProviderInfo[] getServiceProviderInfos(...)"
		serviceProviderInfos = getServiceProviderInfos();
		// End of user code
        return serviceProviderInfos;
    }

    public List<BugzillaChangeRequest> queryBugzillaChangeRequests(HttpServletRequest httpServletRequest, final String serviceProviderId, String where, String prefix, boolean paging, int page, int limit)
    {
        List<BugzillaChangeRequest> resources = null;
        
        
        // Start of user code queryBugzillaChangeRequests
		try {
			List<Bug> bugList = getBugsByComponent(
				httpServletRequest, serviceProviderId, page, limit);
			resources = changeRequestsFromBugList(
				httpServletRequest, bugList, serviceProviderId);
		} catch (IOException | ServletException e) {
			log.error("Failed to fetch bugz from Bugzilla instance", e);
		}
		// End of user code
        return resources;
    }




    public BugzillaChangeRequest getBugzillaChangeRequest(HttpServletRequest httpServletRequest, final String bugId)
    {
        BugzillaChangeRequest aResource = null;
        
        
        // Start of user code getBugzillaChangeRequest
		try {
			aResource = getBugzillaChangeRequestFromServer(httpServletRequest, bugId);
		} catch (Exception e) {
			log.error(String.valueOf(e));
		}
		// End of user code
        return aResource;
    }



    public String getETagFromBugzillaChangeRequest(final BugzillaChangeRequest aResource)
    {
        String eTag = null;
        // Start of user code getETagFromBugzillaChangeRequest
    	Long eTagAsTime = null;

    	if (aResource.getModified() != null) {
    		eTagAsTime = aResource.getModified().getTime();
    	} else if (aResource.getCreated() != null) {
    		eTagAsTime = aResource.getCreated().getTime();
    	} else {
    		eTagAsTime = 0L;
    	}
		eTag = eTagAsTime.toString();
		// End of user code
        return eTag;
    }

}
