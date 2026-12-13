package com.example.spiceshub.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.google.cloud.firestore.annotation.DocumentId;
import com.google.cloud.firestore.annotation.IgnoreExtraProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@IgnoreExtraProperties
@JsonIgnoreProperties(ignoreUnknown = true)
public class User {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_INACTIVE = "INACTIVE";

    @DocumentId
    private String uid;
    private String shopname;
    private String ownername;
    private String phonenumber;
    private String emailid;

    /** BCrypt hash in Firestore. Accepted on input (registration), never serialized to clients. */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    private String gstnumber;
    private String image;
    private long creditlimit;
    private String status;  // PENDING, APPROVED, REJECTED, INACTIVE
    private String role;    // VENDOR or ADMIN
}
